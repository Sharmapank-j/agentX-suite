#include <jni.h>
#include <android/log.h>
#include <llama.h>
#include <mtmd.h>
#include <mtmd-helper.h>

#include <atomic>
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>
#include <sys/stat.h>
#include <unistd.h>

#define TAG "AgentX_LlamaCPP"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

struct AgentXContext {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    llama_context * embeddingCtx = nullptr;
    const llama_vocab * vocab = nullptr;
    mtmd_context * mtmdCtx = nullptr;
    std::atomic<bool> cancelled{false};
    std::mutex generationMutex;
    jlong modelFileBytes = 0;
    bool flashAttentionActive = false;
    bool kvQuantQ8Active = false;
    int activeGpuLayers = 0;
    size_t cachedSystemPrefixLen = 0;
    std::string cachedSystemPromptText;
    std::vector<llama_token> cachedTokens;
    int64_t lastPromptTokens = 0;
    int64_t lastCachedHitTokens = 0;
    int64_t lastPrefillMs = 0;
    int64_t lastDecodeMs = 0;
    int64_t lastGeneratedTokens = 0;
};

static jstring utf8ToJString(JNIEnv * env, const char * bytes, size_t length) {
    if (bytes == nullptr || length == 0) {
        return env->NewStringUTF("");
    }
    // Use stack storage for common token pieces to avoid heap allocation per token.
    constexpr size_t kStackCap = 512;
    jchar stackBuf[kStackCap];
    std::vector<jchar> heapBuf;
    jchar * out = stackBuf;
    size_t outLen = 0;
    const size_t maxUnits = length * 2;
    if (maxUnits > kStackCap) {
        heapBuf.resize(maxUnits);
        out = heapBuf.data();
    }
    size_t i = 0;
    while (i < length) {
        uint32_t codepoint = 0;
        const unsigned char c = static_cast<unsigned char>(bytes[i++]);
        if (c < 0x80) {
            codepoint = c;
        } else if ((c & 0xE0) == 0xC0) {
            if (i >= length) break;
            codepoint = ((c & 0x1F) << 6) |
                        (static_cast<unsigned char>(bytes[i]) & 0x3F);
            i += 1;
        } else if ((c & 0xF0) == 0xE0) {
            if (i + 1 >= length) break;
            codepoint = ((c & 0x0F) << 12) |
                        ((static_cast<unsigned char>(bytes[i]) & 0x3F) << 6) |
                        (static_cast<unsigned char>(bytes[i + 1]) & 0x3F);
            i += 2;
        } else if ((c & 0xF8) == 0xF0) {
            if (i + 2 >= length) break;
            codepoint = ((c & 0x07) << 18) |
                        ((static_cast<unsigned char>(bytes[i]) & 0x3F) << 12) |
                        ((static_cast<unsigned char>(bytes[i + 1]) & 0x3F) << 6) |
                        (static_cast<unsigned char>(bytes[i + 2]) & 0x3F);
            i += 3;
        }
        if (codepoint <= 0xFFFF) {
            out[outLen++] = static_cast<jchar>(codepoint);
        } else {
            codepoint -= 0x10000;
            out[outLen++] = static_cast<jchar>(0xD800 + (codepoint >> 10));
            out[outLen++] = static_cast<jchar>(0xDC00 + (codepoint & 0x3FF));
        }
    }
    return env->NewString(out, static_cast<jsize>(outLen));
}

static size_t getCompleteUtf8Length(const std::string & s) {
    if (s.empty()) return 0;
    const size_t len = s.size();
    size_t i = len;
    while (i > 0 && i > (len > 4 ? len - 4 : 0)) {
        --i;
        unsigned char c = static_cast<unsigned char>(s[i]);
        if ((c & 0x80) == 0) {
            return len;
        }
        if ((c & 0xC0) == 0xC0) {
            size_t needed = 1;
            if ((c & 0xE0) == 0xC0) needed = 2;
            else if ((c & 0xF0) == 0xE0) needed = 3;
            else if ((c & 0xF8) == 0xF0) needed = 4;

            size_t available = len - i;
            if (available < needed) {
                return i;
            } else {
                return len;
            }
        }
    }
    return len;
}

static uint64_t readMemAvailableBytes() {
    FILE * f = fopen("/proc/meminfo", "r");
    if (!f) return 0;
    char line[256];
    unsigned long long memAvailableKb = 0;
    while (fgets(line, sizeof(line), f)) {
        if (sscanf(line, "MemAvailable: %llu kB", &memAvailableKb) == 1) {
            break;
        }
    }
    fclose(f);
    return memAvailableKb * 1024ULL;
}

static uint64_t readTotalPhysicalBytes() {
    const long pages = sysconf(_SC_PHYS_PAGES);
    const long pageSize = sysconf(_SC_PAGESIZE);
    return (pages > 0 && pageSize > 0) ? static_cast<uint64_t>(pages) * static_cast<uint64_t>(pageSize) : 0;
}

static AgentXContext * fromHandle(jlong handle) {
    return reinterpret_cast<AgentXContext *>(static_cast<intptr_t>(handle));
}

static int detectPerformanceCores() {
    long maxFreq = 0;
    const long numCpus = sysconf(_SC_NPROCESSORS_CONF);
    if (numCpus <= 0) return 2;
    std::vector<long> freqs(numCpus, 0);
    for (int i = 0; i < numCpus; ++i) {
        char path[128];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", i);
        FILE * f = fopen(path, "r");
        if (f) {
            long freq = 0;
            if (fscanf(f, "%ld", &freq) == 1) {
                freqs[i] = freq;
                if (freq > maxFreq) maxFreq = freq;
            }
            fclose(f);
        }
    }
    if (maxFreq > 0) {
        int perfCount = 0;
        const long threshold = static_cast<long>(maxFreq * 0.85);
        for (int i = 0; i < numCpus; ++i) {
            if (freqs[i] >= threshold) perfCount++;
        }
        if (perfCount >= 1 && perfCount <= 4) return perfCount;
    }
    return (numCpus >= 8) ? 2 : std::min<int>(4, std::max<int>(1, static_cast<int>(numCpus)));
}

// Fill batch with tokens at consecutive positions starting from pos_0, output logits for the last token
static void batch_set_tokens(llama_batch_ext * batch, const llama_token * tokens, int32_t n_tokens, llama_pos pos_0) {
    if (batch == nullptr || tokens == nullptr || n_tokens <= 0) return;
    llama_batch_ext_clear(batch);
    int32_t last_idx = -1;
    for (int32_t i = 0; i < n_tokens; ++i) {
        const int32_t idx = llama_batch_ext_add_token(batch, 0, tokens[i]);
        const llama_pos pos = pos_0 + i;
        llama_batch_ext_set_pos(batch, idx, &pos);
        last_idx = idx;
    }
    if (last_idx >= 0) {
        llama_batch_ext_set_output_logits(batch, last_idx, true);
    }
}

struct ChatTurn {
    std::string role;
    std::string content;
};

static bool startsWithPrefix(const std::string & s, const char * prefix) {
    const size_t n = std::strlen(prefix);
    return s.size() >= n && s.compare(0, n, prefix) == 0;
}

static bool isPreambleSectionHeader(const std::string & trimmed) {
    return trimmed == "### Relevant User Memory & Profile:" ||
           trimmed == "### Previous Context Summary:" ||
           trimmed == "### System Instructions:" ||
           startsWithPrefix(trimmed, "### Instant Memory") ||
           startsWithPrefix(trimmed, "### Recent Memory") ||
           startsWithPrefix(trimmed, "### Remote Memory") ||
           startsWithPrefix(trimmed, "### Long-Term Memory") ||
           startsWithPrefix(trimmed, "--- RETRIEVED KNOWLEDGE BASE CONTEXT ---");
}

static void appendTurnMerged(std::vector<ChatTurn> & turns, const std::string & role, const std::string & content) {
    if (role.empty() || content.empty()) return;
    if (!turns.empty() && turns.back().role == role) {
        turns.back().content += "\n\n";
        turns.back().content += content;
    } else {
        turns.push_back({role, content});
    }
}

static std::vector<ChatTurn> parsePromptTurns(const std::string & systemPrompt, const std::string & userPrompt) {
    std::vector<ChatTurn> turns;
    std::string combinedSystem = systemPrompt;

    const bool hasRoleMarkers = (userPrompt.find("User:") != std::string::npos ||
                                 userPrompt.find("Assistant:") != std::string::npos);

    if (!hasRoleMarkers) {
        if (!combinedSystem.empty()) turns.push_back({"system", combinedSystem});
        turns.push_back({"user", userPrompt});
        return turns;
    }

    std::string currentRole;
    std::string currentContent;
    std::string trimmed;
    bool inContextPreamble = false;
    bool seenConversationTurn = false;

    size_t start = 0;
    while (start < userPrompt.size()) {
        size_t end = userPrompt.find('\n', start);
        if (end == std::string::npos) end = userPrompt.size();
        const size_t lineLen = end - start;
        const size_t first = userPrompt.find_first_not_of(" \t\r", start);
        if (first == std::string::npos || first >= end) {
            trimmed.clear();
        } else {
            size_t last = end;
            while (last > first && (userPrompt[last - 1] == '\r' || userPrompt[last - 1] == ' ' || userPrompt[last - 1] == '\t')) {
                --last;
            }
            trimmed.assign(userPrompt, first, last - first);
        }

        if (trimmed == "### Conversation History:") {
            inContextPreamble = false;
            start = end + 1;
            continue;
        }
        if (!seenConversationTurn && isPreambleSectionHeader(trimmed)) {
            inContextPreamble = true;
            if (trimmed != "### System Instructions:") {
                if (!combinedSystem.empty()) combinedSystem += "\n\n";
                combinedSystem += trimmed;
            }
            start = end + 1;
            continue;
        }

        if (startsWithPrefix(trimmed, "User:")) {
            inContextPreamble = false;
            seenConversationTurn = true;
            appendTurnMerged(turns, currentRole, currentContent);
            currentContent.clear();
            currentRole = "user";
            currentContent = trimmed.substr(5);
            if (!currentContent.empty() && currentContent[0] == ' ') currentContent.erase(0, 1);
        } else if (startsWithPrefix(trimmed, "Assistant:")) {
            inContextPreamble = false;
            seenConversationTurn = true;
            appendTurnMerged(turns, currentRole, currentContent);
            currentContent.clear();
            currentRole = "assistant";
            currentContent = trimmed.substr(10);
            if (!currentContent.empty() && currentContent[0] == ' ') currentContent.erase(0, 1);
        } else if (startsWithPrefix(trimmed, "System:")) {
            inContextPreamble = false;
            std::string sysContent = trimmed.substr(7);
            if (!sysContent.empty() && sysContent[0] == ' ') sysContent.erase(0, 1);
            if (!sysContent.empty()) {
                if (!combinedSystem.empty()) combinedSystem += "\n";
                combinedSystem += sysContent;
            }
        } else if (inContextPreamble && !seenConversationTurn) {
            if (!trimmed.empty()) {
                if (!combinedSystem.empty()) combinedSystem += "\n";
                combinedSystem += trimmed;
            }
        } else {
            if (currentRole.empty()) currentRole = "user";
            if (!currentContent.empty()) currentContent += '\n';
            currentContent.append(userPrompt, start, lineLen);
        }
        start = end + 1;
    }
    appendTurnMerged(turns, currentRole, currentContent);
    if (!combinedSystem.empty()) {
        turns.insert(turns.begin(), {"system", combinedSystem});
    }
    return turns;
}

static std::vector<std::string> extractStringArray(JNIEnv * env, jobjectArray arr) {
    std::vector<std::string> out;
    if (arr == nullptr) return out;
    const jsize count = env->GetArrayLength(arr);
    out.reserve(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        auto jstr = static_cast<jstring>(env->GetObjectArrayElement(arr, i));
        if (jstr != nullptr) {
            const char * raw = env->GetStringUTFChars(jstr, nullptr);
            if (raw != nullptr) {
                if (raw[0] != '\0') {
                    out.emplace_back(raw);
                }
                env->ReleaseStringUTFChars(jstr, raw);
            }
            env->DeleteLocalRef(jstr);
        }
    }
    return out;
}

static std::string jstringToStdString(JNIEnv * env, jstring jstr) {
    if (jstr == nullptr) return {};
    const char * raw = env->GetStringUTFChars(jstr, nullptr);
    if (raw == nullptr) return {};
    std::string result(raw);
    env->ReleaseStringUTFChars(jstr, raw);
    return result;
}

static std::string formatChatPrompt(
        const llama_model * model,
        const std::string & systemPrompt,
        const std::string & userPrompt,
        bool * outHasSystemTurn = nullptr,
        std::string * outSystemOnlyPrompt = nullptr) {
    if (outHasSystemTurn) *outHasSystemTurn = false;
    if (outSystemOnlyPrompt) outSystemOnlyPrompt->clear();

    const bool isPreformatted = (userPrompt.find("<|start_header_id|>") != std::string::npos ||
                                 userPrompt.find("<|im_start|>") != std::string::npos ||
                                 userPrompt.find("<start_of_turn>") != std::string::npos ||
                                 userPrompt.find("<|user|>") != std::string::npos ||
                                 userPrompt.find("<|system|>") != std::string::npos ||
                                 userPrompt.find("<|assistant|>") != std::string::npos ||
                                 userPrompt.find("[INST]") != std::string::npos);
    if (isPreformatted) {
        return userPrompt;
    }

    const auto turns = parsePromptTurns(systemPrompt, userPrompt);
    if (outHasSystemTurn && !turns.empty() && turns.front().role == "system") {
        *outHasSystemTurn = true;
    }

    const char * chatTemplate = llama_model_chat_template(model, nullptr);
    std::string prompt;
    if (chatTemplate != nullptr) {
        std::vector<llama_chat_message> chatMsgs;
        chatMsgs.reserve(turns.size());
        for (const auto & t : turns) {
            chatMsgs.push_back({ t.role.c_str(), t.content.c_str() });
        }

        size_t capacity = 4096;
        for (const auto & t : turns) capacity += t.content.size() * 3;
        std::vector<char> formatted(capacity);
        int32_t formattedLength = llama_chat_apply_template(
            chatTemplate, chatMsgs.data(), chatMsgs.size(), true, formatted.data(), static_cast<int32_t>(formatted.size()));
        if (formattedLength > static_cast<int32_t>(formatted.size())) {
            formatted.resize(static_cast<size_t>(formattedLength) + 1);
            formattedLength = llama_chat_apply_template(
                chatTemplate, chatMsgs.data(), chatMsgs.size(), true, formatted.data(), static_cast<int32_t>(formatted.size()));
        }
        if (formattedLength > 0 && static_cast<size_t>(formattedLength) < formatted.size()) {
            prompt.assign(formatted.data(), static_cast<size_t>(formattedLength));
            LOGI("Applied native model chat template (%d bytes)", formattedLength);
        }

        if (outSystemOnlyPrompt != nullptr && !turns.empty() && turns.front().role == "system") {
            llama_chat_message sysOnly[1] = {{ "system", turns.front().content.c_str() }};
            std::vector<char> sysBuf(turns.front().content.size() * 2 + 512);
            int32_t sysLen = llama_chat_apply_template(
                chatTemplate, sysOnly, 1, false, sysBuf.data(), static_cast<int32_t>(sysBuf.size()));
            if (sysLen > static_cast<int32_t>(sysBuf.size())) {
                sysBuf.resize(static_cast<size_t>(sysLen) + 1);
                sysLen = llama_chat_apply_template(
                    chatTemplate, sysOnly, 1, false, sysBuf.data(), static_cast<int32_t>(sysBuf.size()));
            }
            if (sysLen > 0 && static_cast<size_t>(sysLen) < sysBuf.size()) {
                outSystemOnlyPrompt->assign(sysBuf.data(), static_cast<size_t>(sysLen));
            }
        }
    }

    if (prompt.empty()) {
        if (!systemPrompt.empty()) prompt += "System: " + systemPrompt + "\n\n";
        for (const auto & t : turns) {
            if (t.role == "system") continue;
            if (t.role == "user") prompt += "User: " + t.content + "\n";
            else if (t.role == "assistant") prompt += "Assistant: " + t.content + "\n";
        }
        prompt += "Assistant:";
        LOGI("Using standard fallback template (%zu bytes)", prompt.size());
    }
    return prompt;
}

static llama_sampler * createSamplerChain(
        const llama_vocab * vocab,
        jfloat temperature,
        jfloat topP,
        jint topK,
        jfloat minP,
        jfloat repetitionPenalty,
        jint seed,
        const std::string & grammarStr = {}) {
    auto samplerParams = llama_sampler_chain_default_params();
    llama_sampler * sampler = llama_sampler_chain_init(samplerParams);
    if (!grammarStr.empty()) {
        llama_sampler * grammarSampler = llama_sampler_init_grammar(vocab, grammarStr.c_str(), "root");
        if (grammarSampler != nullptr) {
            llama_sampler_chain_add(sampler, grammarSampler);
        } else {
            LOGE("Invalid GBNF grammar supplied; continuing unconstrained.");
        }
    }
    const float effectiveRepeatPenalty = repetitionPenalty > 1.0f ? repetitionPenalty : 1.12f;
    if (grammarStr.empty() || repetitionPenalty > 1.0f) {
        const int32_t n_vocab = llama_vocab_n_tokens(vocab);
        llama_sampler_chain_add(
            sampler,
            llama_sampler_init_penalties(n_vocab, 256, effectiveRepeatPenalty, 0.12f, 0.08f));
    }
    if (topK > 0) {
        llama_sampler_chain_add(sampler, llama_sampler_init_top_k(std::max(1, static_cast<int>(topK))));
    }
    if (minP > 0.0f && minP < 1.0f) {
        llama_sampler_chain_add(sampler, llama_sampler_init_min_p(minP, 1));
    }
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(std::clamp(topP, 0.01f, 1.0f), 1));
    if (temperature > 0.0f) {
        llama_sampler_chain_add(sampler, llama_sampler_init_temp(temperature));
        const uint32_t s = seed > 0 ? static_cast<uint32_t>(seed) : LLAMA_DEFAULT_SEED;
        llama_sampler_chain_add(sampler, llama_sampler_init_dist(s));
    } else {
        llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
    }
    return sampler;
}

static bool hasRepetitionLoop(const std::string & text) {
    const size_t len = text.size();
    const size_t maxLongSpan = std::min<size_t>(260, len / 3);
    for (size_t span = 36; span <= maxLongSpan; ++span) {
        const size_t a = len - span;
        const size_t b = a - span;
        const size_t c = b - span;
        if (text.compare(a, span, text, b, span) == 0 &&
            text.compare(b, span, text, c, span) == 0) {
            return true;
        }
    }
    const size_t maxShortSpan = std::min<size_t>(35, len / 5);
    for (size_t span = 14; span <= maxShortSpan; ++span) {
        bool allSame = true;
        for (size_t k = 1; k < 5; ++k) {
            if (text.compare(len - span, span, text, len - span * (k + 1), span) != 0) {
                allSame = false;
                break;
            }
        }
        if (allSame) return true;
    }
    return false;
}

static bool hitStopSequenceTail(
        const std::string & tailWindow,
        size_t latestPieceLen,
        const std::vector<std::string> & stopSequences) {
    for (const auto & stopSeq : stopSequences) {
        if (!stopSeq.empty()) {
            const size_t window = stopSeq.size() + latestPieceLen + 4;
            const size_t startAt = tailWindow.size() > window ? tailWindow.size() - window : 0;
            if (tailWindow.find(stopSeq, startAt) != std::string::npos) {
                return true;
            }
        }
    }
    return false;
}

static jint runGenerationLoop(
        JNIEnv * env,
        AgentXContext * state,
        llama_sampler * sampler,
        llama_batch_ext * batch,
        llama_pos startPos,
        jint maxTokens,
        const std::vector<std::string> & stopSequences,
        jmethodID onToken,
        jobject callback,
        bool appendToCache) {
    const uint32_t n_ctx = llama_n_ctx(state->context);
    const int maxGen = std::clamp(static_cast<int>(maxTokens), 1, 4096);
    int generated = 0;
    char piece[4096];
    std::string utf8Buffer;
    std::string tailWindow;
    tailWindow.reserve(1600);
    llama_pos n_pos = startPos;

    LOGI("Starting token generation loop (maxTokens=%d, n_pos=%d, n_ctx=%u)...", maxGen, n_pos, n_ctx);

    for (int i = 0; i < maxGen; ++i) {
        if (state->cancelled.load()) {
            LOGI("Generation cancelled by user at step %d", i);
            break;
        }
        if (static_cast<uint32_t>(n_pos) >= n_ctx - 2) {
            llama_memory_t mem = llama_get_memory(state->context);
            const llama_pos nKeep = static_cast<llama_pos>(
                std::max<size_t>(4, std::min(state->cachedSystemPrefixLen, static_cast<size_t>(n_ctx / 2))));
            const llama_pos nDiscard = std::max<llama_pos>(16, (n_pos - nKeep) / 2);
            if (mem != nullptr &&
                n_pos > nKeep + nDiscard &&
                llama_memory_seq_rm(mem, 0, nKeep, nKeep + nDiscard)) {
                llama_memory_seq_add(mem, 0, nKeep + nDiscard, n_pos, -nDiscard);
                if (appendToCache && state->cachedTokens.size() > static_cast<size_t>(nKeep)) {
                    const size_t eraseEnd = std::min(
                        state->cachedTokens.size(),
                        static_cast<size_t>(nKeep + nDiscard));
                    state->cachedTokens.erase(
                        state->cachedTokens.begin() + static_cast<std::ptrdiff_t>(nKeep),
                        state->cachedTokens.begin() + static_cast<std::ptrdiff_t>(eraseEnd));
                }
                n_pos -= nDiscard;
                LOGI("Attention-sink KV shift during decode: kept %d sink tokens, dropped %d middle tokens (n_pos=%d/%u)",
                     static_cast<int>(nKeep), static_cast<int>(nDiscard), static_cast<int>(n_pos), n_ctx);
            } else {
                LOGI("Context window limit reached (%u). Gracefully finishing generation.", n_ctx);
                break;
            }
        }

        const llama_token token = llama_sampler_sample(sampler, state->context, -1);
        llama_sampler_accept(sampler, token);
        if (i == 0) {
            LOGI("First token sampled from model: %d", token);
        }

        if (llama_vocab_is_eog(state->vocab, token)) {
            LOGI("EOG token (%d) reached at generation step %d", token, i);
            break;
        }

        const int pieceLength = llama_token_to_piece(
            state->vocab, token, piece, static_cast<int>(sizeof(piece)), 0, true);
        if (pieceLength < 0) {
            LOGE("llama_token_to_piece buffer overflow (needed %d) for token %d", -pieceLength, token);
        } else if (pieceLength > 0) {
            utf8Buffer.append(piece, static_cast<size_t>(pieceLength));
            const size_t completeLen = getCompleteUtf8Length(utf8Buffer);
            if (completeLen > 0) {
                tailWindow.append(utf8Buffer.data(), completeLen);
                // Keep tailWindow bounded in O(1) amortized memory while still > 3 * maxLongSpan
                if (tailWindow.size() > 1536) {
                    tailWindow.erase(0, tailWindow.size() - 960);
                }

                if (hitStopSequenceTail(tailWindow, completeLen, stopSequences)) {
                    utf8Buffer.clear();
                    LOGI("Stop sequence encountered; terminating generation.");
                    break;
                }
                if (hasRepetitionLoop(tailWindow)) {
                    utf8Buffer.clear();
                    LOGI("Repetition loop detected at step %d; terminating generation.", i);
                    break;
                }

                jstring text = utf8ToJString(env, utf8Buffer.data(), completeLen);
                utf8Buffer.erase(0, completeLen);
                if (text != nullptr) {
                    const jboolean keepGoing = env->CallBooleanMethod(callback, onToken, text);
                    env->DeleteLocalRef(text);
                    if (env->ExceptionCheck()) {
                        env->ExceptionClear();
                        break;
                    }
                    ++generated;
                    if (generated % 10 == 0) {
                        LOGI("Streaming generation: %d tokens emitted so far", generated);
                    }
                    if (keepGoing != JNI_TRUE) break;
                }
            } else {
                ++generated;
            }
        }

        batch_set_tokens(batch, &token, 1, n_pos);
        n_pos += 1;

        if (llama_process(state->context, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
            LOGE("llama_process decode failed at step %d", generated);
            state->cachedTokens.clear();
            break;
        }
        if (appendToCache) {
            state->cachedTokens.push_back(token);
        }
    }

    if (!utf8Buffer.empty()) {
        jstring text = utf8ToJString(env, utf8Buffer.data(), utf8Buffer.size());
        if (text != nullptr) {
            env->CallBooleanMethod(callback, onToken, text);
            env->DeleteLocalRef(text);
            if (env->ExceptionCheck()) env->ExceptionClear();
        }
        utf8Buffer.clear();
    }

    return generated;
}

static jlong loadModelInternal(
        const std::string & path,
        jint contextLength,
        jint nThreads,
        jint gpuLayers,
        bool flashAttention,
        bool kvQuantQ8,
        bool warmup) {
    struct stat fileInfo {};
    if (stat(path.c_str(), &fileInfo) != 0 || fileInfo.st_size < 8) {
        LOGE("GGUF path is unreadable or empty: %s", path.c_str());
        return 0;
    }

    const uint64_t totalRam = readTotalPhysicalBytes();
    const uint64_t memAvailable = readMemAvailableBytes();
    const uint64_t totalRamMb = totalRam / (1024ULL * 1024ULL);
    const uint64_t memAvailMb = memAvailable / (1024ULL * 1024ULL);
    const uint64_t modelMb = static_cast<uint64_t>(fileInfo.st_size) / (1024ULL * 1024ULL);

    const size_t slashPos = path.find_last_of('/');
    if (slashPos != std::string::npos) {
        const std::string cacheDir = path.substr(0, slashPos) + "/.agentx_cl_cache";
        mkdir(cacheDir.c_str(), 0755);
        setenv("GGML_OPENCL_KERNEL_CACHE_DIR", cacheDir.c_str(), 0);
    }

    const bool gpuAvailable = llama_supports_gpu_offload();
    // Guard mid-RAM unified-memory mobile GPUs (e.g. 6GB Adreno) from 2x Gfx dev/kgsl allocations
    // and EGL compositor fence stalls by keeping AUTO offload on KleidiAI CPU unless RAM headroom is ample.
    const bool safeRamForGpu = (totalRamMb == 0 || totalRamMb >= 7400ULL) &&
                               (memAvailMb == 0 || memAvailMb >= modelMb * 2ULL + 1200ULL);
    int requestedGpu = 0;
    if (gpuAvailable) {
        if (gpuLayers < 0) {
            requestedGpu = safeRamForGpu ? 99 : 0;
            if (!safeRamForGpu) {
                LOGI("AUTO GPU offload deferred to CPU KleidiAI (totalRam=%llu MB, avail=%llu MB, model=%llu MB) to prevent lmkd/EGL stall",
                     (unsigned long long)totalRamMb, (unsigned long long)memAvailMb, (unsigned long long)modelMb);
            }
        } else if (gpuLayers > 0) {
            requestedGpu = (memAvailMb == 0 || memAvailMb >= modelMb + 1100ULL) ? static_cast<int>(gpuLayers) : 0;
        }
    }

    LOGI("Loading GGUF model: %s (%lld bytes). Total RAM: %llu MB, MemAvailable: %llu MB, gpuAvailable=%d, requestedGpuLayers=%d",
         path.c_str(), (long long)fileInfo.st_size,
         (unsigned long long)totalRamMb,
         (unsigned long long)memAvailMb,
         gpuAvailable ? 1 : 0, requestedGpu);

    auto * state = new AgentXContext();

    int activeGpu = requestedGpu;
    llama_model_params modelParams = llama_model_default_params();
    modelParams.load_mode = LLAMA_LOAD_MODE_MMAP;
    modelParams.n_gpu_layers = activeGpu;
    state->model = llama_model_load_from_file(path.c_str(), modelParams);
    if (state->model == nullptr && activeGpu > 0) {
        LOGI("Retrying GGUF load on CPU (KleidiAI) after GPU offload failure...");
        activeGpu = 0;
        modelParams.n_gpu_layers = 0;
        state->model = llama_model_load_from_file(path.c_str(), modelParams);
    }
    if (state->model == nullptr) {
        LOGE("llama_model_load_from_file failed for: %s", path.c_str());
        delete state;
        return 0;
    }

    const int requestedCtx = static_cast<int>(contextLength);
    int safeCtx = (requestedCtx <= 0) ? 2048 : std::clamp(requestedCtx, 128, 8192);
    if ((totalRamMb > 0 && totalRamMb < 7200ULL) || (memAvailMb > 0 && memAvailMb < 2800ULL)) {
        safeCtx = std::min(safeCtx, 2048);
    }
    const int totalCpus = std::max(1, static_cast<int>(sysconf(_SC_NPROCESSORS_ONLN)));
    const int perfCores = detectPerformanceCores();
    const int requestedThreads = static_cast<int>(nThreads);
    const int decodeThreads = (requestedThreads <= 0)
        ? std::clamp(perfCores, std::min(2, totalCpus), std::min(4, totalCpus))
        : std::clamp(requestedThreads, 1, totalCpus);
    const int batchThreads = (requestedThreads == 1)
        ? 1
        : std::clamp(std::max(decodeThreads, std::min(totalCpus - 1, 6)), 1, totalCpus);

    auto buildContextParams = [&](bool useFa, bool useQ8Kv) {
        llama_context_params cp = llama_context_default_params();
        cp.n_ctx = static_cast<uint32_t>(safeCtx);
        cp.n_batch = std::min<uint32_t>(cp.n_ctx, 512);
        cp.n_ubatch = std::min<uint32_t>(cp.n_batch, 256);
        cp.n_threads = decodeThreads;
        cp.n_threads_batch = batchThreads;
        cp.flash_attn_type = useFa ? LLAMA_FLASH_ATTN_TYPE_ENABLED : LLAMA_FLASH_ATTN_TYPE_AUTO;
        cp.type_k = useQ8Kv ? GGML_TYPE_Q8_0 : GGML_TYPE_F16;
        cp.type_v = useQ8Kv ? GGML_TYPE_Q8_0 : GGML_TYPE_F16;
        cp.kv_unified = true;
        cp.no_perf = false;
        return cp;
    };

    bool activeFa = flashAttention;
    bool activeQ8 = kvQuantQ8;
    auto initContextWithLadder = [&](llama_model * model) -> llama_context * {
        activeFa = flashAttention;
        activeQ8 = kvQuantQ8;
        llama_context * ctx = llama_init_from_model(model, buildContextParams(activeFa, activeQ8));
        if (ctx == nullptr && activeFa && activeQ8) {
            LOGI("Retrying context init keeping Flash Attention with F16 KV cache...");
            activeQ8 = false;
            ctx = llama_init_from_model(model, buildContextParams(true, false));
        }
        if (ctx == nullptr && (activeFa || activeQ8)) {
            LOGI("Retrying context init with standard F16 KV / AUTO Flash Attention...");
            activeFa = false;
            activeQ8 = false;
            ctx = llama_init_from_model(model, buildContextParams(false, false));
        }
        return ctx;
    };

    state->context = initContextWithLadder(state->model);
    if (state->context == nullptr && activeGpu > 0) {
        LOGI("GPU context allocation failed; reloading model cleanly on CPU...");
        llama_model_free(state->model);
        activeGpu = 0;
        modelParams.n_gpu_layers = 0;
        state->model = llama_model_load_from_file(path.c_str(), modelParams);
        if (state->model != nullptr) {
            state->context = initContextWithLadder(state->model);
        }
    }

    if (state->context == nullptr) {
        LOGE("llama_init_from_model failed");
        if (state->model != nullptr) llama_model_free(state->model);
        delete state;
        return 0;
    }

    state->activeGpuLayers = activeGpu;

    state->vocab = llama_model_get_vocab(state->model);
    if (state->vocab == nullptr) {
        llama_free(state->context);
        llama_model_free(state->model);
        delete state;
        return 0;
    }

    state->flashAttentionActive = activeFa;
    state->kvQuantQ8Active = activeQ8;
    const uint64_t kvPerTokenBytes = activeQ8 ? 34ULL * 1024ULL : 64ULL * 1024ULL;
    const uint64_t contextEstimate = static_cast<uint64_t>(safeCtx) * kvPerTokenBytes;
    state->modelFileBytes = static_cast<jlong>(static_cast<uint64_t>(fileInfo.st_size) + contextEstimate);

    if (warmup) {
        const llama_token bos = llama_vocab_bos(state->vocab);
        if (bos != LLAMA_TOKEN_NULL) {
            llama_batch_ext * warmBatch = llama_batch_ext_init(state->context);
            if (warmBatch != nullptr) {
                batch_set_tokens(warmBatch, &bos, 1, 0);
                llama_process(state->context, LLAMA_PROCESS_TYPE_DECODE, warmBatch);
                llama_memory_t mem = llama_get_memory(state->context);
                if (mem != nullptr) llama_memory_clear(mem, true);
                llama_batch_ext_free(warmBatch);
                LOGI("Completed native 1-token warmup pass");
            }
        }
    }

    const uint32_t loggedBatch = std::min<uint32_t>(static_cast<uint32_t>(safeCtx), 512);
    LOGI("Loaded GGUF model with llama.cpp; working_set=%lld bytes, n_ctx=%u, n_batch=%u, fa=%d, kv=%s, gpu_layers=%d, decode_threads=%d, batch_threads=%d (perf_cores=%d/%d)",
         (long long) state->modelFileBytes, static_cast<uint32_t>(safeCtx), loggedBatch,
         activeFa ? 1 : 0, activeQ8 ? "Q8_0" : "F16", state->activeGpuLayers,
         decodeThreads, batchThreads, perfCores, totalCpus);
    return static_cast<jlong>(reinterpret_cast<intptr_t>(state));
}

extern "C" {

static void agentxLlamaLogCallback(enum ggml_log_level level, const char * text, void *) {
    if (text == nullptr || text[0] == '\0') return;
    int prio = ANDROID_LOG_INFO;
    if (level == GGML_LOG_LEVEL_ERROR) prio = ANDROID_LOG_ERROR;
    else if (level == GGML_LOG_LEVEL_WARN) prio = ANDROID_LOG_WARN;
    else if (level == GGML_LOG_LEVEL_DEBUG) prio = ANDROID_LOG_DEBUG;
    __android_log_print(prio, TAG, "%s", text);
}

JNIEXPORT jboolean JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeInit(JNIEnv *, jobject) {
    llama_log_set(agentxLlamaLogCallback, nullptr);
    llama_backend_init();
    LOGI("Upstream llama.cpp backend initialized (gpu_offload=%d, system_info=%s)",
         llama_supports_gpu_offload() ? 1 : 0, llama_print_system_info());
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeIsGpuOffloadSupported(JNIEnv *, jobject) {
    return llama_supports_gpu_offload() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeGetEngineBanner(JNIEnv * env, jobject) {
    const bool hasGpu = llama_supports_gpu_offload();
#ifdef GGML_USE_CPU_KLEIDIAI
    const std::string banner = hasGpu
        ? "llama.cpp (616c931) • OpenCL GPU + KleidiAI • FlashAttn • Q8 KV"
        : "llama.cpp (616c931) • KleidiAI + NEON DotProd • FlashAttn • Q8 KV";
#else
    const std::string banner = hasGpu
        ? "llama.cpp (616c931) • OpenCL GPU • FlashAttn • Q8 KV"
        : "llama.cpp (616c931) • NEON DotProd • FlashAttn • Q8 KV";
#endif
    return env->NewStringUTF(banner.c_str());
}

JNIEXPORT jlong JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeLoadModel(
        JNIEnv * env, jobject, jstring modelPath, jint contextLength, jint nThreads, jint gpuLayers) {
    if (modelPath == nullptr) return 0;
    return loadModelInternal(jstringToStdString(env, modelPath), contextLength, nThreads, gpuLayers, true, true, false);
}

JNIEXPORT jlong JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeLoadModelWithOptions(
        JNIEnv * env, jobject, jstring modelPath, jint contextLength, jint nThreads, jint gpuLayers,
        jboolean flashAttention, jboolean kvQuantQ8, jboolean warmup) {
    if (modelPath == nullptr) return 0;
    return loadModelInternal(
        jstringToStdString(env, modelPath),
        contextLength, nThreads, gpuLayers,
        flashAttention == JNI_TRUE,
        kvQuantQ8 == JNI_TRUE,
        warmup == JNI_TRUE
    );
}

static jint internalGenerate(
        JNIEnv * env, jlong handle, jstring systemPromptString, jstring userPromptString,
        jint maxTokens, jfloat temperature, jfloat topP, jint topK, jfloat minP,
        jfloat repetitionPenalty, jint seed, jobjectArray stopSequencesArray,
        jstring grammarString, jobject callback) {
    AgentXContext * state = fromHandle(handle);
    if (state == nullptr || state->context == nullptr || userPromptString == nullptr || callback == nullptr) return -1;
    std::lock_guard<std::mutex> guard(state->generationMutex);
    state->cancelled.store(false);

    const std::string userPrompt = jstringToStdString(env, userPromptString);
    const std::string systemPrompt = jstringToStdString(env, systemPromptString);
    const std::string grammarStr = jstringToStdString(env, grammarString);
    const std::vector<std::string> stopSequences = extractStringArray(env, stopSequencesArray);

    bool hasSystemTurn = false;
    std::string systemOnlyPrompt;
    const std::string prompt = formatChatPrompt(
        state->model, systemPrompt, userPrompt, &hasSystemTurn, &systemOnlyPrompt);

    jclass callbackClass = env->GetObjectClass(callback);
    jmethodID onToken = callbackClass == nullptr ? nullptr :
        env->GetMethodID(callbackClass, "onToken", "(Ljava/lang/String;)Z");
    if (onToken == nullptr) return -1;

    const int n_prompt = -llama_tokenize(
        state->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
        nullptr, 0, true, true);
    if (n_prompt <= 0) {
        LOGE("llama_tokenize size query failed for prompt length %zu", prompt.size());
        return -1;
    }

    std::vector<llama_token> promptTokens(static_cast<size_t>(n_prompt));
    if (llama_tokenize(
            state->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
            promptTokens.data(), static_cast<int32_t>(promptTokens.size()), true, true) < 0) {
        LOGE("llama_tokenize failed to tokenize prompt");
        return -1;
    }

    if (hasSystemTurn && !systemOnlyPrompt.empty()) {
        if (state->cachedSystemPromptText != systemOnlyPrompt) {
            const int n_sys = -llama_tokenize(
                state->vocab, systemOnlyPrompt.c_str(), static_cast<int32_t>(systemOnlyPrompt.size()),
                nullptr, 0, true, true);
            if (n_sys > 0 && static_cast<size_t>(n_sys) < promptTokens.size()) {
                state->cachedSystemPrefixLen = static_cast<size_t>(n_sys);
                state->cachedSystemPromptText = systemOnlyPrompt;
            } else {
                state->cachedSystemPrefixLen = 0;
                state->cachedSystemPromptText.clear();
            }
        }
    } else {
        state->cachedSystemPrefixLen = 0;
        state->cachedSystemPromptText.clear();
    }

    const uint32_t n_ctx = llama_n_ctx(state->context);
    if (static_cast<uint32_t>(promptTokens.size()) >= n_ctx - 32) {
        const size_t maxAllowed = static_cast<size_t>(std::max<int32_t>(32, static_cast<int32_t>(n_ctx) - 64));
        // Sliding-window attention sink: pin initial system prompt tokens [0..keepHead)
        const size_t keepHead = std::min(state->cachedSystemPrefixLen, maxAllowed / 2);
        const size_t keepTail = maxAllowed - keepHead;
        const size_t dropEnd = promptTokens.size() - keepTail;
        if (dropEnd > keepHead) {
            LOGI("Sliding window shift: kept %zu system sink + latest %zu tokens (dropped %zu middle tokens)",
                 keepHead, keepTail, dropEnd - keepHead);
            promptTokens.erase(
                promptTokens.begin() + static_cast<std::ptrdiff_t>(keepHead),
                promptTokens.begin() + static_cast<std::ptrdiff_t>(dropEnd));
        }
    }

    // Prefix KV-Cache reuse: retain shared tokenized prefix (always re-eval last prompt token for logits)
    llama_memory_t mem = llama_get_memory(state->context);
    size_t commonPrefixLen = 0;
    const size_t maxCompare = std::min(state->cachedTokens.size(), promptTokens.size());
    while (commonPrefixLen < maxCompare && state->cachedTokens[commonPrefixLen] == promptTokens[commonPrefixLen]) {
        ++commonPrefixLen;
    }
    size_t reuseLen = (promptTokens.size() > 1) ? std::min(commonPrefixLen, promptTokens.size() - 1) : 0;
    if (reuseLen >= static_cast<size_t>(n_ctx)) {
        reuseLen = 0;
    }

    bool reusedCache = false;
    if (reuseLen > 0 && mem != nullptr) {
        if (llama_memory_seq_rm(mem, 0, static_cast<llama_pos>(reuseLen), -1)) {
            state->cachedTokens.resize(reuseLen);
            reusedCache = true;
        }
    }
    if (!reusedCache) {
        reuseLen = 0;
        if (mem != nullptr) {
            llama_memory_clear(mem, true);
        }
        state->cachedTokens.clear();
    }

    llama_batch_ext * batch = llama_batch_ext_init(state->context);
    if (batch == nullptr) {
        LOGE("llama_batch_ext_init failed");
        state->cachedTokens.clear();
        return -1;
    }

    const int32_t n_batch = static_cast<int32_t>(llama_n_batch(state->context));
    int32_t n_pos = static_cast<int32_t>(reuseLen);

    LOGI("Prompt tokens=%zu (KV cache hit=%zu, delta_eval=%zu, n_batch=%d, fa=%d, kv=%s)...",
         promptTokens.size(), reuseLen, promptTokens.size() - reuseLen, n_batch,
         state->flashAttentionActive ? 1 : 0, state->kvQuantQ8Active ? "Q8_0" : "F16");

    const auto tPrefillStart = std::chrono::steady_clock::now();
    for (int32_t i = static_cast<int32_t>(reuseLen); i < static_cast<int32_t>(promptTokens.size()); i += n_batch) {
        if (state->cancelled.load()) {
            llama_batch_ext_free(batch);
            return 0;
        }
        const int32_t n_eval = std::min(static_cast<int32_t>(promptTokens.size()) - i, n_batch);
        batch_set_tokens(batch, promptTokens.data() + i, n_eval, i);
        if (llama_process(state->context, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
            LOGE("Prompt evaluation failed in llama_process at chunk offset %d", i);
            state->cachedTokens.clear();
            if (mem != nullptr) llama_memory_clear(mem, true);
            llama_batch_ext_free(batch);
            return -1;
        }
        state->cachedTokens.insert(state->cachedTokens.end(), promptTokens.begin() + i, promptTokens.begin() + i + n_eval);
        n_pos = i + n_eval;
    }
    const auto tPrefillEnd = std::chrono::steady_clock::now();
    const int64_t prefillMs = std::chrono::duration_cast<std::chrono::milliseconds>(tPrefillEnd - tPrefillStart).count();
    LOGI("Prompt evaluation finished in %lld ms (%zu cached tokens at n_pos=%d).",
         (long long)prefillMs, state->cachedTokens.size(), n_pos);

    llama_sampler * sampler = createSamplerChain(
        state->vocab, temperature, topP, topK, minP, repetitionPenalty, seed, grammarStr);

    const auto tDecodeStart = std::chrono::steady_clock::now();
    const jint generated = runGenerationLoop(
        env, state, sampler, batch, static_cast<llama_pos>(n_pos),
        maxTokens, stopSequences, onToken, callback, /*appendToCache*/ true);
    const auto tDecodeEnd = std::chrono::steady_clock::now();
    const int64_t decodeMs = std::chrono::duration_cast<std::chrono::milliseconds>(tDecodeEnd - tDecodeStart).count();

    state->lastPromptTokens = static_cast<int64_t>(promptTokens.size());
    state->lastCachedHitTokens = static_cast<int64_t>(reuseLen);
    state->lastPrefillMs = prefillMs;
    state->lastDecodeMs = decodeMs;
    state->lastGeneratedTokens = static_cast<int64_t>(generated);

    LOGI("Finished native generation: emitted=%d, prefill=%lldms, decode=%lldms (%.2f tok/s)",
         generated, (long long)prefillMs, (long long)decodeMs,
         decodeMs > 0 ? (generated * 1000.0 / decodeMs) : 0.0);

    llama_batch_ext_free(batch);
    llama_sampler_free(sampler);
    return generated;
}

// 12-argument JNI method (defaults min_p = 0.05f)
JNIEXPORT jint JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeGenerate(
        JNIEnv * env, jobject, jlong handle, jstring systemPromptString, jstring userPromptString,
        jint maxTokens, jfloat temperature, jfloat topP, jint topK, jfloat repetitionPenalty,
        jint seed, jobjectArray stopSequencesArray, jobject callback) {
    return internalGenerate(env, handle, systemPromptString, userPromptString,
                            maxTokens, temperature, topP, topK, 0.05f, repetitionPenalty,
                            seed, stopSequencesArray, nullptr, callback);
}

// 13-argument JNI method with explicit Min-P sampling parameter
JNIEXPORT jint JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeGenerateWithSampling(
        JNIEnv * env, jobject, jlong handle, jstring systemPromptString, jstring userPromptString,
        jint maxTokens, jfloat temperature, jfloat topP, jint topK, jfloat minP,
        jfloat repetitionPenalty, jint seed, jobjectArray stopSequencesArray, jobject callback) {
    return internalGenerate(env, handle, systemPromptString, userPromptString,
                            maxTokens, temperature, topP, topK, minP, repetitionPenalty,
                            seed, stopSequencesArray, nullptr, callback);
}

// 14-argument JNI method with Min-P + optional GBNF grammar constraints
JNIEXPORT jint JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeGenerateWithGrammar(
        JNIEnv * env, jobject, jlong handle, jstring systemPromptString, jstring userPromptString,
        jint maxTokens, jfloat temperature, jfloat topP, jint topK, jfloat minP,
        jfloat repetitionPenalty, jint seed, jobjectArray stopSequencesArray,
        jstring grammarString, jobject callback) {
    return internalGenerate(env, handle, systemPromptString, userPromptString,
                            maxTokens, temperature, topP, topK, minP, repetitionPenalty,
                            seed, stopSequencesArray, grammarString, callback);
}

// Backward-compatible 7-argument overload
JNIEXPORT jint JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeGenerateLegacy(
        JNIEnv * env, jobject, jlong handle, jstring systemPromptString, jstring userPromptString,
        jint maxTokens, jfloat temperature, jfloat topP, jobject callback) {
    return internalGenerate(env, handle, systemPromptString, userPromptString,
                            maxTokens, temperature, topP, 40, 0.05f, 1.1f, 0, nullptr, nullptr, callback);
}

JNIEXPORT jboolean JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeLoadVisionProjector(
        JNIEnv * env, jobject, jlong handle, jstring mmprojPath) {
    AgentXContext * state = fromHandle(handle);
    if (state == nullptr || state->model == nullptr || mmprojPath == nullptr) {
        return JNI_FALSE;
    }
    const std::string path = jstringToStdString(env, mmprojPath);

    std::lock_guard<std::mutex> guard(state->generationMutex);
    if (state->mtmdCtx != nullptr) {
        mtmd_free(state->mtmdCtx);
        state->mtmdCtx = nullptr;
    }

    struct stat fileInfo {};
    if (stat(path.c_str(), &fileInfo) != 0 || fileInfo.st_size < 8) {
        LOGE("Vision projector path is unreadable or empty: %s", path.c_str());
        return JNI_FALSE;
    }

    mtmd_context_params mparams = mtmd_context_params_default();
    mparams.use_gpu = (state->activeGpuLayers > 0);
    mparams.n_threads = std::clamp(detectPerformanceCores(), 2, 4);
    mparams.warmup = false;
    state->mtmdCtx = mtmd_init_from_file(path.c_str(), state->model, mparams);
    if (state->mtmdCtx == nullptr && mparams.use_gpu) {
        mparams.use_gpu = false;
        state->mtmdCtx = mtmd_init_from_file(path.c_str(), state->model, mparams);
    }
    if (state->mtmdCtx == nullptr) {
        LOGE("mtmd_init_from_file failed for projector: %s", path.c_str());
        return JNI_FALSE;
    }

    LOGI("Successfully initialized mtmd vision projector: %s (%lld bytes)", path.c_str(), (long long)fileInfo.st_size);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeSupportsVision(
        JNIEnv *, jobject, jlong handle) {
    AgentXContext * state = fromHandle(handle);
    if (state == nullptr || state->mtmdCtx == nullptr) return JNI_FALSE;
    return mtmd_support_vision(state->mtmdCtx) ? JNI_TRUE : JNI_FALSE;
}

static jint internalGenerateMultimodal(
        JNIEnv * env, jlong handle, jstring systemPromptString, jstring userPromptString,
        jbyteArray imageBytes, jint maxTokens, jfloat temperature, jfloat topP, jint topK,
        jfloat minP, jfloat repetitionPenalty, jint seed, jobjectArray stopSequencesArray, jobject callback) {
    AgentXContext * state = fromHandle(handle);
    if (state == nullptr || state->context == nullptr || userPromptString == nullptr || callback == nullptr) return -1;

    if (imageBytes == nullptr || state->mtmdCtx == nullptr) {
        return internalGenerate(env, handle, systemPromptString, userPromptString,
                                maxTokens, temperature, topP, topK, minP, repetitionPenalty,
                                seed, stopSequencesArray, nullptr, callback);
    }

    jsize imageLen = env->GetArrayLength(imageBytes);
    if (imageLen <= 0) {
        return internalGenerate(env, handle, systemPromptString, userPromptString,
                                maxTokens, temperature, topP, topK, minP, repetitionPenalty,
                                seed, stopSequencesArray, nullptr, callback);
    }

    jbyte * rawImage = env->GetByteArrayElements(imageBytes, nullptr);
    if (rawImage == nullptr) {
        return internalGenerate(env, handle, systemPromptString, userPromptString,
                                maxTokens, temperature, topP, topK, minP, repetitionPenalty,
                                seed, stopSequencesArray, nullptr, callback);
    }

    mtmd_helper_init_opt opt = mtmd_helper_init_opt_default();
    auto res = mtmd_helper_bitmap_init_from_buf(
        state->mtmdCtx,
        reinterpret_cast<const unsigned char *>(rawImage),
        static_cast<size_t>(imageLen),
        false,
        opt
    );
    env->ReleaseByteArrayElements(imageBytes, rawImage, JNI_ABORT);

    if (!res.bitmap) {
        LOGE("Failed to decode image buffer into mtmd_bitmap; falling back to text generation");
        return internalGenerate(env, handle, systemPromptString, userPromptString,
                                maxTokens, temperature, topP, topK, minP, repetitionPenalty,
                                seed, stopSequencesArray, nullptr, callback);
    }

    std::lock_guard<std::mutex> guard(state->generationMutex);
    state->cancelled.store(false);

    const std::string userPrompt = jstringToStdString(env, userPromptString);
    const std::string systemPrompt = jstringToStdString(env, systemPromptString);
    const std::vector<std::string> stopSequences = extractStringArray(env, stopSequencesArray);

    const std::string marker = mtmd_default_marker();
    const std::string userWithMarker = marker + "\n" + userPrompt;
    const std::string formattedPrompt = formatChatPrompt(state->model, systemPrompt, userWithMarker);

    mtmd_input_text inputText = {
        formattedPrompt.c_str(),
        formattedPrompt.size(),
        /*add_special*/ true,
        /*parse_special*/ true
    };
    const mtmd_bitmap * bitmaps[] = { res.bitmap };

    mtmd_input_chunks * chunks = mtmd_input_chunks_init();
    if (chunks == nullptr) {
        mtmd_bitmap_free(res.bitmap);
        return -1;
    }

    int32_t tokRes = mtmd_tokenize(state->mtmdCtx, chunks, &inputText, bitmaps, 1);
    if (tokRes != 0) {
        LOGE("mtmd_tokenize failed with code %d", tokRes);
        mtmd_input_chunks_free(chunks);
        mtmd_bitmap_free(res.bitmap);
        return -1;
    }

    llama_memory_t mem = llama_get_memory(state->context);
    if (mem != nullptr) {
        llama_memory_clear(mem, true);
    }
    state->cachedTokens.clear();

    const int32_t n_batch = static_cast<int32_t>(llama_n_batch(state->context));
    llama_pos n_past = 0;

    const auto tPrefillStart = std::chrono::steady_clock::now();
    int32_t evalRes = mtmd_helper_eval_chunks(
        state->mtmdCtx,
        state->context,
        chunks,
        0, // n_past
        0, // seq_id
        n_batch,
        true, // logits_last
        &n_past
    );
    const auto tPrefillEnd = std::chrono::steady_clock::now();
    const int64_t prefillMs = std::chrono::duration_cast<std::chrono::milliseconds>(tPrefillEnd - tPrefillStart).count();

    mtmd_input_chunks_free(chunks);
    mtmd_bitmap_free(res.bitmap);

    if (evalRes != 0) {
        LOGE("mtmd_helper_eval_chunks failed with code %d", evalRes);
        return -1;
    }

    LOGI("Multimodal prompt & image evaluated in %lld ms up to n_past=%d", (long long)prefillMs, n_past);

    jclass callbackClass = env->GetObjectClass(callback);
    jmethodID onToken = callbackClass == nullptr ? nullptr :
        env->GetMethodID(callbackClass, "onToken", "(Ljava/lang/String;)Z");
    if (onToken == nullptr) return -1;

    llama_sampler * sampler = createSamplerChain(
        state->vocab, temperature, topP, topK, minP, repetitionPenalty, seed);

    llama_batch_ext * batch = llama_batch_ext_init(state->context);
    if (batch == nullptr) {
        llama_sampler_free(sampler);
        return -1;
    }

    const auto tDecodeStart = std::chrono::steady_clock::now();
    const jint generated = runGenerationLoop(
        env, state, sampler, batch, n_past,
        maxTokens, stopSequences, onToken, callback, /*appendToCache*/ false);
    const auto tDecodeEnd = std::chrono::steady_clock::now();
    const int64_t decodeMs = std::chrono::duration_cast<std::chrono::milliseconds>(tDecodeEnd - tDecodeStart).count();

    state->lastPromptTokens = static_cast<int64_t>(n_past);
    state->lastCachedHitTokens = 0;
    state->lastPrefillMs = prefillMs;
    state->lastDecodeMs = decodeMs;
    state->lastGeneratedTokens = static_cast<int64_t>(generated);

    llama_batch_ext_free(batch);
    llama_sampler_free(sampler);
    LOGI("Finished native multimodal generation: emitted=%d, prefill=%lldms, decode=%lldms",
         generated, (long long)prefillMs, (long long)decodeMs);
    return generated;
}

JNIEXPORT jint JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeGenerateMultimodal(
        JNIEnv * env, jobject, jlong handle, jstring systemPromptString, jstring userPromptString,
        jbyteArray imageBytes, jint maxTokens, jfloat temperature, jfloat topP, jint topK,
        jfloat repetitionPenalty, jint seed, jobjectArray stopSequencesArray, jobject callback) {
    return internalGenerateMultimodal(
        env, handle, systemPromptString, userPromptString, imageBytes,
        maxTokens, temperature, topP, topK, 0.05f, repetitionPenalty, seed, stopSequencesArray, callback);
}

JNIEXPORT jint JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeGenerateMultimodalWithSampling(
        JNIEnv * env, jobject, jlong handle, jstring systemPromptString, jstring userPromptString,
        jbyteArray imageBytes, jint maxTokens, jfloat temperature, jfloat topP, jint topK,
        jfloat minP, jfloat repetitionPenalty, jint seed, jobjectArray stopSequencesArray, jobject callback) {
    return internalGenerateMultimodal(
        env, handle, systemPromptString, userPromptString, imageBytes,
        maxTokens, temperature, topP, topK, minP, repetitionPenalty, seed, stopSequencesArray, callback);
}

JNIEXPORT jfloatArray JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeComputeEmbedding(
        JNIEnv * env, jobject, jlong handle, jstring textString) {
    AgentXContext * state = fromHandle(handle);
    if (state == nullptr || state->model == nullptr || state->vocab == nullptr || textString == nullptr) {
        return nullptr;
    }
    const std::string input = jstringToStdString(env, textString);
    if (input.empty()) return nullptr;

    std::lock_guard<std::mutex> guard(state->generationMutex);
    if (state->embeddingCtx == nullptr) {
        llama_context_params cp = llama_context_default_params();
        cp.n_ctx = 512;
        cp.n_batch = 512;
        cp.n_ubatch = 512;
        cp.embeddings = true;
        cp.pooling_type = LLAMA_POOLING_TYPE_MEAN;
        const int totalCpus = std::max(1, static_cast<int>(sysconf(_SC_NPROCESSORS_ONLN)));
        cp.n_threads = std::min(4, totalCpus);
        cp.n_threads_batch = cp.n_threads;
        cp.no_perf = true;
        state->embeddingCtx = llama_init_from_model(state->model, cp);
        if (state->embeddingCtx == nullptr) {
            LOGE("Failed to initialize dedicated embedding context");
            return nullptr;
        }
    }

    const int n_tok = -llama_tokenize(state->vocab, input.c_str(), static_cast<int32_t>(input.size()), nullptr, 0, true, true);
    if (n_tok <= 0) return nullptr;
    std::vector<llama_token> tokens(static_cast<size_t>(n_tok));
    if (llama_tokenize(state->vocab, input.c_str(), static_cast<int32_t>(input.size()), tokens.data(), static_cast<int32_t>(tokens.size()), true, true) < 0) {
        return nullptr;
    }
    if (tokens.size() > 510) {
        tokens.resize(510);
    }

    llama_memory_t embMem = llama_get_memory(state->embeddingCtx);
    if (embMem != nullptr) llama_memory_clear(embMem, true);

    llama_batch_ext * batch = llama_batch_ext_init(state->embeddingCtx);
    if (batch == nullptr) return nullptr;
    batch_set_tokens(batch, tokens.data(), static_cast<int32_t>(tokens.size()), 0);
    const enum llama_process_type procType = llama_model_has_encoder(state->model) ? LLAMA_PROCESS_TYPE_ENCODE : LLAMA_PROCESS_TYPE_DECODE;
    const int rc = llama_process(state->embeddingCtx, procType, batch);
    llama_batch_ext_free(batch);
    if (rc != 0) {
        LOGE("Embedding llama_process failed with code %d", rc);
        return nullptr;
    }

    const int32_t n_embd = llama_model_n_embd(state->model);
    if (n_embd <= 0) return nullptr;
    const float * rawVec = llama_get_embeddings_seq(state->embeddingCtx, 0);
    if (rawVec == nullptr) {
        rawVec = llama_get_embeddings_ith(state->embeddingCtx, -1);
    }
    if (rawVec == nullptr) {
        LOGE("llama_get_embeddings returned null");
        return nullptr;
    }

    std::vector<float> normalized(static_cast<size_t>(n_embd));
    double normSq = 0.0;
    for (int32_t i = 0; i < n_embd; ++i) {
        normSq += static_cast<double>(rawVec[i]) * static_cast<double>(rawVec[i]);
    }
    const float invNorm = normSq > 1e-12 ? static_cast<float>(1.0 / std::sqrt(normSq)) : 1.0f;
    for (int32_t i = 0; i < n_embd; ++i) {
        normalized[i] = rawVec[i] * invNorm;
    }

    jfloatArray outArr = env->NewFloatArray(static_cast<jsize>(n_embd));
    if (outArr != nullptr) {
        env->SetFloatArrayRegion(outArr, 0, static_cast<jsize>(n_embd), normalized.data());
    }
    return outArr;
}

JNIEXPORT void JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeCancel(
        JNIEnv *, jobject, jlong handle) {
    AgentXContext * state = fromHandle(handle);
    if (state != nullptr) state->cancelled.store(true);
}

JNIEXPORT jlong JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeGetMemoryUsage(
        JNIEnv *, jobject, jlong handle) {
    AgentXContext * state = fromHandle(handle);
    return state == nullptr ? 0 : state->modelFileBytes;
}

JNIEXPORT jlongArray JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeGetLastStats(
        JNIEnv * env, jobject, jlong handle) {
    jlong values[5] = {0, 0, 0, 0, 0};
    AgentXContext * state = fromHandle(handle);
    if (state != nullptr) {
        values[0] = static_cast<jlong>(state->lastPromptTokens);
        values[1] = static_cast<jlong>(state->lastCachedHitTokens);
        values[2] = static_cast<jlong>(state->lastPrefillMs);
        values[3] = static_cast<jlong>(state->lastDecodeMs);
        values[4] = static_cast<jlong>(state->lastGeneratedTokens);
    }
    jlongArray arr = env->NewLongArray(5);
    if (arr != nullptr) {
        env->SetLongArrayRegion(arr, 0, 5, values);
    }
    return arr;
}

JNIEXPORT jboolean JNICALL
Java_com_agentx_core_inference_llamacpp_LlamaCppNativeBridge_nativeFree(
        JNIEnv *, jobject, jlong handle) {
    AgentXContext * state = fromHandle(handle);
    if (state == nullptr) return JNI_FALSE;
    std::lock_guard<std::mutex> guard(state->generationMutex);
    state->cancelled.store(true);
    if (state->mtmdCtx != nullptr) {
        mtmd_free(state->mtmdCtx);
        state->mtmdCtx = nullptr;
    }
    if (state->embeddingCtx != nullptr) {
        llama_free(state->embeddingCtx);
        state->embeddingCtx = nullptr;
    }
    if (state->context != nullptr) llama_free(state->context);
    if (state->model != nullptr) llama_model_free(state->model);
    delete state;
    return JNI_TRUE;
}

} // extern "C"
