// 简易语音输入（STT）示例：Chrome 需使用 webkitSpeechRecognition
(function() {
  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SpeechRecognition) {
    console.warn("当前浏览器不支持语音识别（SpeechRecognition）。");
    return;
  }

  const rec = new SpeechRecognition();
  rec.lang = "zh-CN";      // 根据需要设置
  rec.interimResults = false;
  rec.continuous = false;

  const btn = document.getElementById("btnMic");
  const input = document.getElementById("questionInput"); // 输入框 ID
  if (!btn || !input) return;

  let listening = false;

  btn.addEventListener("click", () => {
    if (listening) {
      rec.stop();
      return;
    }
    try {
      rec.start();
      listening = true;
      btn.innerText = "正在聆听…(点击停止)";
    } catch (e) {
      // 一些浏览器对快速重复 start 会抛错
    }
  });

  rec.onresult = (e) => {
    const transcript = Array.from(e.results).map(r => r[0].transcript).join("");
    if (transcript && input) {
      input.value = transcript;
      // 也可以在此自动触发“发送”按钮
      // document.getElementById("btnSend")?.click();
    }
  };

  rec.onend = () => {
    listening = false;
    btn.innerText = "🎤 语音输入";
  };

  rec.onerror = () => {
    listening = false;
    btn.innerText = "🎤 语音输入";
  };
})();