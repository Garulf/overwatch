package com.garulf.overwatch.backup.share

val SHARE_PAGE_HTML = """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Overwatch backup</title>
<style>
  body { margin: 0; padding: 24px 16px; background: #06090D; color: #DFE3E6; font-family: sans-serif; }
  main { max-width: 480px; margin: 0 auto; }
  h1 { color: #FFFFFF; font-size: 22px; }
  h2 { color: #FFFFFF; font-size: 16px; margin-top: 28px; }
  p { color: #8B97A3; line-height: 1.4; }
  input, button, textarea { font-size: 16px; padding: 10px 14px; border-radius: 6px; border: 0; box-sizing: border-box; }
  input[type=text], input[type=file], textarea { width: 100%; background: #172636; color: #FFFFFF; }
  textarea { display: block; font-family: inherit; }
  button { background: #1A9FFF; color: #FFFFFF; font-weight: bold; margin-top: 10px; }
  #status { margin-top: 20px; color: #7DCB5C; min-height: 1.4em; }
  #status.error { color: #FFFFFF; }
</style>
</head>
<body>
<main>
  <h1>Overwatch backup</h1>
  <p>Enter the 6-digit code shown on the TV.</p>
  <input id="code" type="text" inputmode="numeric" maxlength="6" autocomplete="off" placeholder="000000">

  <h2>Download</h2>
  <p>Save this TV's settings as a file.</p>
  <form id="download" method="get" action="/backup">
    <input id="downloadCode" type="hidden" name="code">
    <button type="submit">Download backup</button>
  </form>

  <h2>Upload</h2>
  <p>Send a backup file to this TV. The TV asks you to confirm before anything changes.</p>
  <input id="file" type="file" accept=".json,application/json">
  <button id="upload" type="button">Upload backup</button>

  <h2>YouTube channels</h2>
  <p>Paste channel IDs or youtube.com/channel/ links, one per line, or choose subscriptions.csv from a Google Takeout export of your YouTube data.</p>
  <textarea id="channels" rows="6"></textarea>
  <input id="channelsFile" type="file" accept=".csv,.txt,text/csv,text/plain">
  <button id="addChannels" type="button">Add channels</button>

  <div id="status" role="status"></div>
</main>
<script>
(function () {
  var codeInput = document.getElementById('code');
  var statusBox = document.getElementById('status');
  function say(text, error) { statusBox.textContent = text; statusBox.className = error ? 'error' : ''; }
  document.getElementById('download').addEventListener('submit', function () {
    document.getElementById('downloadCode').value = codeInput.value;
  });
  document.getElementById('upload').addEventListener('click', function () {
    var file = document.getElementById('file').files[0];
    if (!file) { say('Choose a file first.', true); return; }
    fetch('/backup', { method: 'POST', headers: { 'X-Overwatch-Code': codeInput.value }, body: file })
      .then(function (r) { return r.text().then(function (t) { say(t, !r.ok); }); })
      .catch(function () { say('Could not reach the TV.', true); });
  });
  document.getElementById('addChannels').addEventListener('click', function () {
    var file = document.getElementById('channelsFile').files[0];
    var text = document.getElementById('channels').value;
    if (!file && !text.trim()) { say('Paste channels or choose a file first.', true); return; }
    fetch('/channels', { method: 'POST', headers: { 'X-Overwatch-Code': codeInput.value }, body: file || text })
      .then(function (r) { return r.text().then(function (t) { say(t, !r.ok); }); })
      .catch(function () { say('Could not reach the TV.', true); });
  });
})();
</script>
</body>
</html>
""".trimIndent()
