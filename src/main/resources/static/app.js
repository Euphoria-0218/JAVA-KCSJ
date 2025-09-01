const chat = document.getElementById('chat');
const input = document.getElementById('q');
const askBtn = document.getElementById('askBtn');
const updateBtn = document.getElementById('updateBtn');
const speakToggle = document.getElementById('speakToggle');

function appendMessage(role, text, sources) {
  const wrap = document.createElement('div');
  wrap.className = `msg ${role}`;
  const bubble = document.createElement('div');
  bubble.className = 'bubble';
  bubble.innerText = text;
  wrap.appendChild(bubble);

  if (role === 'bot' && sources && sources.length) {
    const src = document.createElement('div');
    src.className = 'sources';
    src.innerHTML = '参考来源： ' + sources.map(s => {
      const safeTitle = s.title || '(来源)';
      const u = s.url || '#';
      return `<a href="${u}" target="_blank" rel="noopener">${safeTitle}</a>`;
    }).join(' · ');
    wrap.appendChild(src);
  }

  chat.appendChild(wrap);
  chat.scrollTop = chat.scrollHeight;

  if (role === 'bot' && speakToggle.checked && 'speechSynthesis' in window) {
    try {
      const uttr = new SpeechSynthesisUtterance(text.replace(/<[^>]+>/g, ''));
      uttr.lang = 'zh-CN';
      window.speechSynthesis.speak(uttr);
    } catch (e) {}
  }
}

async function ask() {
  const q = input.value.trim();
  if (!q) return;
  input.value = '';
  appendMessage('user', q);

  try {
    const res = await fetch(`/api/ask?q=${encodeURIComponent(q)}`);
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const data = await res.json();
    const ans = (data && data.answer) ? data.answer.replace(/<mark>/g, '').replace(/<\/mark>/g, '') : '没有得到有效回答。';
    appendMessage('bot', ans, data.sources || []);
  } catch (e) {
    appendMessage('bot', `请求失败：${e.message}`);
  }
}

askBtn.addEventListener('click', ask);
input.addEventListener('keydown', (e) => {
  if (e.key === 'Enter') ask();
});

updateBtn.addEventListener('click', async () => {
  updateBtn.disabled = true;
  const prev = updateBtn.innerText;
  updateBtn.innerText = '更新中…';
  try {
    const res = await fetch('/api/admin/crawl/default', { method: 'POST' });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const data = await res.json();
    appendMessage('bot', `知识库更新完成，本次收录/更新文档 ${data.count} 篇。`);
  } catch (e) {
    appendMessage('bot', `更新失败：${e.message}`);
  } finally {
    updateBtn.disabled = false;
    updateBtn.innerText = prev;
  }
});