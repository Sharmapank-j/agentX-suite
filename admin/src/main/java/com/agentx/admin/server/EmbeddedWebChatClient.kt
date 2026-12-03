package com.agentx.admin.server

/**
 * Embedded, self-contained single-page web client served directly by AgentXAdminServer on port 8080.
 * Allows any device on the local network (laptop, iPad, desktop, smart TV) to interact with the
 * phone's hosted model without installing any application.
 *
 * Contains 0 external CDN dependencies so it operates 100% offline on local Wi-Fi.
 */
object EmbeddedWebChatClient {

    val HTML: String = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>AgentX Serve • Edge AI Gateway</title>
<style>
:root {
  --bg-dark: #07090E;
  --surface: #0E131F;
  --surface-elevated: #161D2E;
  --border: #232D42;
  --cyan: #00F0FF;
  --cyan-dim: rgba(0, 240, 255, 0.15);
  --indigo: #6366F1;
  --mint: #10B981;
  --text-primary: #F8FAFC;
  --text-muted: #94A3B8;
  --user-bubble: #0E2A47;
  --assistant-bubble: #161D2E;
  --code-bg: #07090E;
  --code-fg: #E2E8F0;
}
[data-theme="light"] {
  --bg-dark: #F3F6FA;
  --surface: #FFFFFF;
  --surface-elevated: #F8FAFC;
  --border: #CBD5E1;
  --cyan: #0077B6;
  --cyan-dim: rgba(0, 119, 182, 0.12);
  --indigo: #4F46E5;
  --mint: #059669;
  --text-primary: #0F172A;
  --text-muted: #475569;
  --user-bubble: #E0F2FE;
  --assistant-bubble: #FFFFFF;
  --code-bg: #0F172A;
  --code-fg: #F8FAFC;
}
* { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
body { background: var(--bg-dark); color: var(--text-primary); height: 100vh; display: flex; flex-direction: column; transition: background 0.2s, color 0.2s; }
header { background: var(--surface); border-bottom: 1px solid var(--border); padding: 12px 20px; display: flex; align-items: center; justify-content: space-between; }
.logo-group { display: flex; align-items: center; gap: 12px; }
.logo-badge { width: 34px; height: 34px; border-radius: 50%; background: linear-gradient(135deg, var(--cyan), var(--indigo)); display: flex; align-items: center; justify-content: center; font-weight: 900; color: #FFFFFF; font-size: 16px; }
.title-group h1 { font-size: 15px; font-weight: 700; color: var(--text-primary); }
.title-group p { font-size: 11px; color: var(--cyan); }
.status-pill { display: flex; align-items: center; gap: 6px; background: var(--cyan-dim); border: 1px solid var(--cyan); padding: 4px 10px; border-radius: 20px; font-size: 11px; color: var(--cyan); font-weight: 600; }
.status-dot { width: 7px; height: 7px; border-radius: 50%; background: var(--mint); animation: pulse 2s infinite; }
@keyframes pulse { 0% { opacity: 0.4; } 50% { opacity: 1; } 100% { opacity: 0.4; } }
.controls-bar { background: var(--surface-elevated); border-bottom: 1px solid var(--border); padding: 8px 20px; display: flex; gap: 10px; align-items: center; font-size: 12px; flex-wrap: wrap; }
select, input[type="text"] { background: var(--surface); border: 1px solid var(--border); color: var(--text-primary); padding: 6px 10px; border-radius: 6px; font-size: 12px; outline: none; }
select:focus, input[type="text"]:focus { border-color: var(--cyan); }
.hud-metrics { margin-left: auto; display: flex; gap: 12px; color: var(--text-muted); font-size: 11px; font-family: monospace; flex-wrap: wrap; }
main { flex: 1; overflow-y: auto; padding: 20px; display: flex; flex-direction: column; gap: 16px; }
.msg { max-width: 82%; padding: 12px 16px; border-radius: 12px; font-size: 14px; line-height: 1.55; word-break: break-word; position: relative; }
.msg.user { align-self: flex-end; background: var(--user-bubble); border: 1px solid var(--cyan); border-bottom-right-radius: 2px; }
.msg.assistant { align-self: flex-start; background: var(--assistant-bubble); border: 1px solid var(--border); border-bottom-left-radius: 2px; }
.msg-top { display: flex; align-items: center; justify-content: space-between; gap: 10px; margin-bottom: 6px; }
.msg-header { font-size: 10px; font-weight: 700; text-transform: uppercase; letter-spacing: 0.5px; }
.copy-btn { background: transparent; color: var(--text-muted); border: 1px solid var(--border); border-radius: 4px; padding: 2px 7px; font-size: 10px; font-weight: 600; cursor: pointer; }
.copy-btn:hover { color: var(--cyan); border-color: var(--cyan); opacity: 1; }
.user .msg-header { color: var(--cyan); }
.assistant .msg-header { color: var(--indigo); }
.msg-content h1, .msg-content h2, .msg-content h3 { margin: 8px 0 4px; font-weight: 700; }
.msg-content ul { margin: 4px 0 6px 18px; }
.msg-content code.inline { background: var(--cyan-dim); padding: 1px 5px; border-radius: 4px; font-family: monospace; font-size: 12px; }
.think-box { background: var(--bg-dark); border: 1px solid var(--border); border-radius: 8px; padding: 6px 10px; margin-bottom: 8px; font-size: 12px; color: var(--text-muted); }
.think-box summary { cursor: pointer; font-weight: 700; color: var(--cyan); font-size: 11px; }
.think-body { margin-top: 6px; white-space: pre-wrap; font-family: monospace; font-size: 11.5px; }
pre { background: var(--code-bg); padding: 10px; border-radius: 6px; overflow-x: auto; margin: 8px 0; border: 1px solid var(--border); font-family: monospace; font-size: 12px; color: var(--code-fg); }
footer { background: var(--surface); border-top: 1px solid var(--border); padding: 12px 20px; }
.input-row { display: flex; gap: 10px; }
textarea { flex: 1; background: var(--surface-elevated); border: 1px solid var(--border); color: var(--text-primary); padding: 10px 14px; border-radius: 8px; font-size: 14px; resize: none; height: 46px; outline: none; }
textarea:focus { border-color: var(--cyan); }
button { background: linear-gradient(135deg, var(--cyan), var(--indigo)); color: #FFFFFF; border: none; padding: 0 20px; border-radius: 8px; font-weight: 700; font-size: 13px; cursor: pointer; transition: opacity 0.2s; }
button:hover { opacity: 0.9; }
button:disabled { opacity: 0.4; cursor: not-allowed; }
.empty-hero { display: flex; flex-direction: column; align-items: center; justify-content: center; height: 100%; text-align: center; color: var(--text-muted); gap: 10px; }
.empty-hero h2 { color: var(--text-primary); font-size: 18px; }
.badge { background: var(--cyan-dim); color: var(--cyan); padding: 2px 8px; border-radius: 4px; font-size: 11px; }
</style>
</head>
<body>
<header>
  <div class="logo-group">
    <div class="logo-badge">X</div>
    <div class="title-group">
      <h1>AgentX Serve • Host Gateway</h1>
      <p id="engineSub">On-Device OpenAI API Server</p>
    </div>
  </div>
  <div class="status-pill">
    <div class="status-dot"></div>
    <span id="hostStatus">ONLINE • 8080</span>
  </div>
</header>

<div class="controls-bar">
  <label>Session:
    <select id="sessionSelect"></select>
  </label>
  <button id="newSessionBtn" type="button" style="padding: 5px 10px; font-size: 11px;">+ New</button>
  <label>Agent:
    <select id="roleSelect">
      <option value="DIRECT">Direct Chat</option>
      <option value="SUPERVISOR">Supervisor (Multi-Agent)</option>
      <option value="RESEARCHER">Researcher</option>
      <option value="SPECIALIST">Specialist</option>
      <option value="REVIEWER">Reviewer</option>
    </select>
  </label>
  <label>Model:
    <select id="modelSelect">
      <option value="default">Active Host Model</option>
    </select>
  </label>
  <label>API Key:
    <input type="text" id="apiKeyInput" placeholder="Optional client key..." style="width: 150px;" />
  </label>
  <label>System:
    <input type="text" id="sysPromptInput" placeholder="Optional system persona..." style="width: 180px;" />
  </label>
  <label>Temp:
    <input type="number" id="tempInput" value="0.7" min="0" max="2" step="0.05" style="width: 60px;" />
  </label>
  <label>Min-P:
    <input type="number" id="minPInput" value="0.05" min="0" max="0.5" step="0.01" style="width: 64px;" />
  </label>
  <button id="exportBtn" type="button" style="padding: 5px 10px; font-size: 11px; background: var(--surface); color: var(--text-primary); border: 1px solid var(--border);">Export .md</button>
  <button id="themeBtn" type="button" style="padding: 5px 10px; font-size: 11px; background: var(--surface); color: var(--text-primary); border: 1px solid var(--border);">Theme</button>
  <button id="clearBtn" type="button" style="padding: 5px 10px; font-size: 11px; background: var(--surface); color: var(--text-muted); border: 1px solid var(--border);">Clear</button>
  <div class="hud-metrics">
    <span>Ping: <strong id="pingVal">--</strong></span>
    <span>TTFT: <strong id="ttftVal">--</strong></span>
    <span>Speed: <strong id="speedVal">--</strong></span>
    <span>KV: <strong id="kvVal">--</strong></span>
  </div>
</div>

<main id="chatFeed">
  <div class="empty-hero" id="emptyHero">
    <div class="badge">HOSTED ON ANDROID PHONE</div>
    <h2>Chat with On-Device AI</h2>
    <p style="font-size: 13px; max-width: 420px;">This interface is served directly from the host phone's local HTTP server. Messages stream in real-time via Server-Sent Events.</p>
  </div>
</main>

<div id="canvasModal" style="display:none; position:fixed; inset:0; background:rgba(0,0,0,0.72); z-index:99; align-items:center; justify-content:center; padding:20px;">
  <div style="background:var(--surface); border:1px solid var(--border); border-radius:12px; width:min(900px, 95vw); height:min(680px, 88vh); display:flex; flex-direction:column; overflow:hidden;">
    <div style="padding:10px 16px; border-bottom:1px solid var(--border); display:flex; align-items:center; justify-content:space-between;">
      <strong id="canvasTitle" style="font-size:13px;">Artifact Canvas</strong>
      <div style="display:flex; gap:8px;">
        <button id="canvasToggleBtn" type="button" style="padding:4px 10px; font-size:11px;">Preview</button>
        <button id="canvasCloseBtn" type="button" style="padding:4px 10px; font-size:11px; background:#EF4444;">Close</button>
      </div>
    </div>
    <iframe id="canvasFrame" sandbox="" style="flex:1; border:none; background:#fff; display:none;"></iframe>
    <pre id="canvasCode" style="flex:1; margin:0; border:none; border-radius:0; overflow:auto;"></pre>
  </div>
</div>

<footer>
  <form id="chatForm" class="input-row">
    <textarea id="promptInput" placeholder="Ask your hosted model anything... (Enter to send, Shift+Enter for newline)"></textarea>
    <button type="submit" id="sendBtn">Send</button>
    <button type="button" id="stopBtn" style="display:none; background:#EF4444; color:#FFFFFF;">Stop</button>
  </form>
</footer>

<script>
const chatFeed = document.getElementById('chatFeed');
const emptyHero = document.getElementById('emptyHero');
const promptInput = document.getElementById('promptInput');
const sendBtn = document.getElementById('sendBtn');
const stopBtn = document.getElementById('stopBtn');
const roleSelect = document.getElementById('roleSelect');
const sessionSelect = document.getElementById('sessionSelect');
const canvasModal = document.getElementById('canvasModal');
const canvasFrame = document.getElementById('canvasFrame');
const canvasCode = document.getElementById('canvasCode');
const canvasToggleBtn = document.getElementById('canvasToggleBtn');
let canvasIsHtml = false;
let canvasShowPreview = false;

document.getElementById('canvasCloseBtn').addEventListener('click', () => { canvasModal.style.display = 'none'; });
canvasToggleBtn.addEventListener('click', () => {
  if (!canvasIsHtml) return;
  canvasShowPreview = !canvasShowPreview;
  canvasFrame.style.display = canvasShowPreview ? 'block' : 'none';
  canvasCode.style.display = canvasShowPreview ? 'none' : 'block';
  canvasToggleBtn.innerText = canvasShowPreview ? 'Code' : 'Preview';
});

function openCanvas(lang, rawCode) {
  document.getElementById('canvasTitle').innerText = (lang || 'CODE').toUpperCase() + ' Canvas';
  canvasCode.textContent = rawCode;
  canvasIsHtml = (lang === 'html' || lang === 'htm' || lang === 'svg' || rawCode.toLowerCase().includes('<html'));
  canvasShowPreview = canvasIsHtml;
  canvasToggleBtn.style.display = canvasIsHtml ? 'inline-block' : 'none';
  if (canvasIsHtml) {
    canvasFrame.srcdoc = rawCode;
    canvasFrame.style.display = 'block';
    canvasCode.style.display = 'none';
    canvasToggleBtn.innerText = 'Code';
  } else {
    canvasFrame.style.display = 'none';
    canvasCode.style.display = 'block';
  }
  canvasModal.style.display = 'flex';
}

const modelSelect = document.getElementById('modelSelect');
const apiKeyInput = document.getElementById('apiKeyInput');
const sysPromptInput = document.getElementById('sysPromptInput');
const themeBtn = document.getElementById('themeBtn');
const pingVal = document.getElementById('pingVal');
const ttftVal = document.getElementById('ttftVal');
const speedVal = document.getElementById('speedVal');
const kvVal = document.getElementById('kvVal');
const engineSub = document.getElementById('engineSub');
let activeAbort = null;

if (localStorage.getItem('agentx_theme') === 'light') {
  document.documentElement.setAttribute('data-theme', 'light');
}
themeBtn.addEventListener('click', () => {
  const isLight = document.documentElement.getAttribute('data-theme') === 'light';
  const next = isLight ? 'dark' : 'light';
  if (next === 'light') document.documentElement.setAttribute('data-theme', 'light');
  else document.documentElement.removeAttribute('data-theme');
  localStorage.setItem('agentx_theme', next);
});

const savedKey = localStorage.getItem('agentx_api_key');
if (savedKey) apiKeyInput.value = savedKey;
apiKeyInput.addEventListener('change', () => localStorage.setItem('agentx_api_key', apiKeyInput.value.trim()));

const savedSys = localStorage.getItem('agentx_sys_prompt');
if (savedSys) sysPromptInput.value = savedSys;
sysPromptInput.addEventListener('change', () => localStorage.setItem('agentx_sys_prompt', sysPromptInput.value.trim()));

// Ping Health
async function checkHealth() {
  const start = performance.now();
  try {
    const res = await fetch('/health');
    const data = await res.json();
    const lat = Math.round(performance.now() - start);
    pingVal.innerText = lat + 'ms';
    if (data.activeLocalModel) {
      document.getElementById('hostStatus').innerText = 'HOSTING: ' + data.activeLocalModel.substring(0, 18);
    }
    if (data.engineOptimization) {
      const opt = data.engineOptimization;
      const flags = [];
      if (opt.flashAttention) flags.push('FA');
      if (opt.kvQuantQ8) flags.push('Q8_0 KV');
      if (opt.contextLength) flags.push(opt.contextLength + ' ctx');
      engineSub.innerText = 'On-Device OpenAI Server • ' + flags.join(' • ');
    }
  } catch (e) {
    pingVal.innerText = 'ERR';
  }
}
checkHealth();
setInterval(checkHealth, 8000);

// Fetch Models
async function fetchModels() {
  try {
    const res = await fetch('/v1/models');
    const data = await res.json();
    if (data && data.data && data.data.length > 0) {
      modelSelect.innerHTML = '';
      const sorted = [...data.data].sort((a, b) => (b.metadata?.isLoaded ? 1 : 0) - (a.metadata?.isLoaded ? 1 : 0));
      sorted.forEach(m => {
        const opt = document.createElement('option');
        opt.value = m.id;
        opt.innerText = m.metadata?.isLoaded ? (m.id + ' [LOADED]') : m.id;
        if (m.metadata?.isLoaded) opt.selected = true;
        modelSelect.appendChild(opt);
      });
    }
  } catch (e) {}
}
fetchModels();

stopBtn.addEventListener('click', () => {
  if (activeAbort) {
    activeAbort.abort();
    activeAbort = null;
  }
});

// Chat Submission + Session Persistence
let sessions = [];
try { sessions = JSON.parse(localStorage.getItem('agentx_serve_sessions') || '[]'); } catch (_) { sessions = []; }
if (!Array.isArray(sessions) || sessions.length === 0) {
  sessions = [{ id: 's_' + Date.now(), title: 'Session 1', messages: [] }];
}
let activeSessionId = sessions[0].id;
const history = sessions[0].messages;

function saveSessions() {
  try { localStorage.setItem('agentx_serve_sessions', JSON.stringify(sessions.slice(0, 20))); } catch (_) {}
}

function renderSessionOptions() {
  sessionSelect.innerHTML = '';
  sessions.forEach(s => {
    const opt = document.createElement('option');
    opt.value = s.id;
    opt.innerText = s.title;
    if (s.id === activeSessionId) opt.selected = true;
    sessionSelect.appendChild(opt);
  });
}

function loadActiveSession() {
  const s = sessions.find(x => x.id === activeSessionId) || sessions[0];
  activeSessionId = s.id;
  history.length = 0;
  s.messages.forEach(m => history.push(m));
  chatFeed.innerHTML = '';
  if (history.length === 0) {
    chatFeed.appendChild(emptyHero);
    emptyHero.style.display = 'flex';
  } else {
    history.forEach(m => appendMsg(m.role === 'user' ? 'You' : 'AgentX', m.content, m.role === 'user' ? 'user' : 'assistant'));
  }
  renderSessionOptions();
}

document.getElementById('newSessionBtn').addEventListener('click', () => {
  const next = { id: 's_' + Date.now(), title: 'Session ' + (sessions.length + 1), messages: [] };
  sessions.unshift(next);
  activeSessionId = next.id;
  saveSessions();
  loadActiveSession();
});

sessionSelect.addEventListener('change', () => {
  activeSessionId = sessionSelect.value;
  loadActiveSession();
});

loadActiveSession();

document.getElementById('chatForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  const text = promptInput.value.trim();
  if (!text) return;

  if (emptyHero) emptyHero.style.display = 'none';

  // Append user message
  appendMsg('You', text, 'user');
  promptInput.value = '';
  sendBtn.style.display = 'none';
  stopBtn.style.display = 'inline-block';

  history.push({ role: 'user', content: text });
  const curSess = sessions.find(s => s.id === activeSessionId);
  if (curSess) {
    if (curSess.messages.length === 0) curSess.title = text.substring(0, 24);
    curSess.messages = [...history];
    saveSessions();
    renderSessionOptions();
  }

  // Assistant placeholder
  const selectedRole = roleSelect.value || 'DIRECT';
  const assistantBubble = appendMsg(selectedRole === 'DIRECT' ? 'AgentX' : 'AgentX • ' + selectedRole, '', 'assistant');
  const contentSpan = assistantBubble.querySelector('.msg-content');

  const startTime = performance.now();
  let firstTokenTime = null;
  let tokenCount = 0;
  let fullResponse = '';
  activeAbort = new AbortController();

  const payloadMessages = [];
  const sysVal = sysPromptInput.value.trim();
  if (sysVal) payloadMessages.push({ role: 'system', content: sysVal });
  history.forEach(m => payloadMessages.push(m));

  try {
    const headers = { 'Content-Type': 'application/json' };
    const key = apiKeyInput.value.trim();
    if (key) {
      headers['Authorization'] = 'Bearer ' + key;
      headers['X-API-Key'] = key;
    }

    if (selectedRole !== 'DIRECT') {
      const execRes = await fetch('/v1/agents/execute', {
        method: 'POST',
        headers,
        signal: activeAbort.signal,
        body: JSON.stringify({
          role: selectedRole,
          prompt: text,
          system_prompt: sysVal || undefined,
          temperature: parseFloat(document.getElementById('tempInput').value) || 0.5,
          min_p: parseFloat(document.getElementById('minPInput').value) || 0.05
        })
      });
      if (!execRes.ok) {
        contentSpan.innerText = 'Error ' + execRes.status + ': ' + (await execRes.text());
        return;
      }
      const data = await execRes.json();
      fullResponse = data.output || data.choices?.[0]?.message?.content || '';
      assistantBubble.dataset.raw = fullResponse;
      contentSpan.innerHTML = renderMarkdown(fullResponse);
      ttftVal.innerText = Math.round(performance.now() - startTime) + 'ms';
      history.push({ role: 'assistant', content: fullResponse });
      if (curSess) { curSess.messages = [...history]; saveSessions(); }
      return;
    }

    const res = await fetch('/v1/chat/completions', {
      method: 'POST',
      headers,
      signal: activeAbort.signal,
      body: JSON.stringify({
        model: modelSelect.value || 'default',
        messages: payloadMessages,
        temperature: parseFloat(document.getElementById('tempInput').value) || 0.7,
        min_p: parseFloat(document.getElementById('minPInput').value) || 0.05,
        stream: true
      })
    });

    if (!res.ok) {
      const err = await res.text();
      contentSpan.innerText = 'Error ' + res.status + ': ' + err;
      return;
    }

    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    let partial = '';

    while (true) {
      const { done, value } = await reader.read();
      if (done) break;

      partial += decoder.decode(value, { stream: true });
      const lines = partial.split('\n');
      partial = lines.pop();

      for (const line of lines) {
        const trimmed = line.trim();
        if (trimmed.startsWith('data: ')) {
          const payload = trimmed.substring(6).trim();
          if (payload === '[DONE]') break;
          try {
            const parsed = JSON.parse(payload);
            if (parsed.error && parsed.error.message) {
              contentSpan.innerText = (fullResponse ? fullResponse + '\n\n' : '') + '⚠️ ' + parsed.error.message;
              break;
            }
            if (parsed.timings) {
              if (parsed.timings.predicted_per_second > 0) {
                speedVal.innerText = Number(parsed.timings.predicted_per_second).toFixed(1) + ' t/s';
              }
              if (parsed.timings.kv_cache_hit_percent !== undefined) {
                kvVal.innerText = parsed.timings.kv_cache_hit_percent + '%';
              }
            }
            const delta = parsed.choices?.[0]?.delta?.content;
            if (delta) {
              if (firstTokenTime === null) {
                firstTokenTime = performance.now();
                ttftVal.innerText = Math.round(firstTokenTime - startTime) + 'ms';
              }
              tokenCount++;
              fullResponse += delta;
              contentSpan.innerHTML = renderMarkdown(fullResponse);
              assistantBubble.dataset.raw = fullResponse;
              chatFeed.scrollTop = chatFeed.scrollHeight;

              const elapsedSec = (performance.now() - firstTokenTime) / 1000;
              if (elapsedSec > 0) {
                speedVal.innerText = (tokenCount / elapsedSec).toFixed(1) + ' t/s';
              }
            }
          } catch (_) {}
        }
      }
    }
    if (fullResponse) {
      history.push({ role: 'assistant', content: fullResponse });
      assistantBubble.dataset.raw = fullResponse;
    }
  } catch (err) {
    if (err.name === 'AbortError') {
      if (fullResponse) history.push({ role: 'assistant', content: fullResponse });
      contentSpan.innerHTML = renderMarkdown((fullResponse || '') + '\n\n[Stopped by user]');
    } else {
      contentSpan.innerText = 'Network error: ' + err.message;
    }
  } finally {
    activeAbort = null;
    stopBtn.style.display = 'none';
    sendBtn.style.display = 'inline-block';
  }
});

promptInput.addEventListener('keydown', (e) => {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault();
    document.getElementById('chatForm').dispatchEvent(new Event('submit'));
  }
});

document.getElementById('exportBtn').addEventListener('click', () => {
  if (!history.length) return;
  const md = history.map(m => '### ' + (m.role === 'user' ? 'User' : 'Assistant') + '\n' + m.content).join('\n\n');
  const blob = new Blob([md], { type: 'text/markdown;charset=utf-8' });
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = 'agentx-serve-chat.md';
  a.click();
  URL.revokeObjectURL(a.href);
});

document.getElementById('clearBtn').addEventListener('click', () => {
  chatFeed.innerHTML = '';
  history.length = 0;
  chatFeed.appendChild(emptyHero);
  emptyHero.style.display = 'flex';
  ttftVal.innerText = '--';
  speedVal.innerText = '--';
  kvVal.innerText = '--';
});

function appendMsg(sender, text, type) {
  const div = document.createElement('div');
  div.className = 'msg ' + type;
  div.dataset.raw = text || '';
  const top = document.createElement('div');
  top.className = 'msg-top';
  const hdr = document.createElement('div');
  hdr.className = 'msg-header';
  hdr.innerText = sender;
  const copyBtn = document.createElement('button');
  copyBtn.type = 'button';
  copyBtn.className = 'copy-btn';
  copyBtn.innerText = 'Copy';
  copyBtn.addEventListener('click', () => {
    const raw = div.dataset.raw || div.querySelector('.msg-content').innerText;
    if (navigator.clipboard) navigator.clipboard.writeText(raw);
    copyBtn.innerText = 'Copied';
    setTimeout(() => { copyBtn.innerText = 'Copy'; }, 1500);
  });
  top.appendChild(hdr);
  top.appendChild(copyBtn);
  const body = document.createElement('div');
  body.className = 'msg-content';
  body.innerHTML = type === 'assistant' ? renderMarkdown(text || '') : escapeHtml(text || '').replace(/\n/g, '<br/>');
  div.appendChild(top);
  div.appendChild(body);
  chatFeed.appendChild(div);
  chatFeed.scrollTop = chatFeed.scrollHeight;
  return div;
}

function renderMarkdown(src) {
  if (!src) return '';
  let out = src;
  let thinkHtml = '';
  const thinkOpen = out.toLowerCase().indexOf('<think>');
  if (thinkOpen !== -1) {
    const afterOpen = out.substring(thinkOpen + 7);
    const thinkClose = afterOpen.toLowerCase().indexOf('</think>');
    if (thinkClose !== -1) {
      const thought = afterOpen.substring(0, thinkClose).trim();
      thinkHtml = '<details class="think-box"><summary>Reasoning Trace</summary><div class="think-body">' + escapeHtml(thought) + '</div></details>';
      out = out.substring(0, thinkOpen) + afterOpen.substring(thinkClose + 8);
    } else {
      thinkHtml = '<details class="think-box" open><summary>Reasoning...</summary><div class="think-body">' + escapeHtml(afterOpen.trim()) + '</div></details>';
      out = out.substring(0, thinkOpen);
    }
  }
  const codeBlocks = [];
  out = out.replace(/```([\w-]*)\r?\n?([\s\S]*?)```/g, function(_, lang, code) {
    const idx = codeBlocks.length;
    const trimmedCode = code.trimEnd();
    const encoded = encodeURIComponent(trimmedCode);
    const l = (lang || 'code').toLowerCase();
    codeBlocks.push('<div style="position:relative;"><button type="button" class="copy-btn" style="position:absolute;top:6px;right:8px;" onclick="openCanvas(\'' + l + '\', decodeURIComponent(\'' + encoded + '\'))">Canvas</button><pre><code>' + escapeHtml(trimmedCode) + '</code></pre></div>');
    return '@@CODEBLOCK_' + idx + '@@';
  });
  out = out.replace(/\\alpha/g, 'α').replace(/\\beta/g, 'β').replace(/\\sum/g, '∑').replace(/\\sqrt/g, '√').replace(/\\leq/g, '≤').replace(/\\geq/g, '≥').replace(/\\neq/g, '≠').replace(/\\times/g, '×').replace(/\\pm/g, '±');
  out = escapeHtml(out);
  out = out.replace(/\[([^\]]+)\]\((https?:\/\/[^)]+)\)/g, '<a href="$2" target="_blank" rel="noopener" style="color:var(--cyan);">$1</a>');
  out = out.replace(/`([^`]+)`/g, '<code class="inline">$1</code>');
  out = out.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
  out = out.replace(/\*([^*]+)\*/g, '<em>$1</em>');
  out = out.replace(/^### (.+)$/gm, '<h3>$1</h3>');
  out = out.replace(/^## (.+)$/gm, '<h2>$1</h2>');
  out = out.replace(/^# (.+)$/gm, '<h1>$1</h1>');
  out = out.replace(/^[-*] (.+)$/gm, '<li>$1</li>');
  out = out.replace(/(<li>.*<\/li>\n?)+/g, function(m) { return '<ul>' + m + '</ul>'; });
  out = out.replace(/\n/g, '<br/>');
  codeBlocks.forEach(function(html, idx) {
    out = out.replace('@@CODEBLOCK_' + idx + '@@', html);
  });
  return thinkHtml + out;
}

function escapeHtml(str) {
  return str.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}
</script>
</body>
</html>
""".trimIndent()
}
