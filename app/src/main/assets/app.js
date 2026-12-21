(() => {
  const $ = (id) => document.getElementById(id);
  const status = $('connection');
  const message = $('message');
  const overlayPermissionStatus = $('overlayPermissionStatus');
  let active = false;
  let latest = '';
  let latestChartData = '';

  function setStatus(on) {
    active = !!on;
    status.className = `status ${active ? 'active' : 'stopped'}`;
    status.innerHTML = `<i></i> ${active ? 'CAPTURING' : 'STOPPED'}`;
  }

  function updateOverlayPermission(granted) {
    overlayPermissionStatus.textContent = granted
      ? 'Granted — floating overlay is available for live screen analysis.'
      : 'Not granted — selected-image analysis still works without it.';
    overlayPermissionStatus.className = `permission-state ${granted ? 'granted' : 'not-granted'}`;
  }

  $('overlayBtn').addEventListener('click', () => {
    if (window.LisaAndroid) LisaAndroid.requestOverlayPermission();
    else message.textContent = 'Open this dashboard inside the Lisa Trade AI Android app.';
  });

  $('chooseChartBtn').addEventListener('click', () => {
    if (window.LisaAndroid) LisaAndroid.chooseChartImage();
    else message.textContent = 'Open this dashboard inside the Lisa Trade AI Android app.';
  });

  $('startBtn').addEventListener('click', () => {
    if (window.LisaAndroid) LisaAndroid.startCapture();
    else message.textContent = 'Open this dashboard inside the Lisa Trade AI Android app.';
  });

  $('stopBtn').addEventListener('click', () => {
    if (window.LisaAndroid) LisaAndroid.stopCapture();
    setStatus(false);
    message.textContent = 'Capture stop requested.';
  });

  $('applyAxis').addEventListener('click', () => {
    const top = Number($('topPrice').value);
    const bottom = Number($('bottomPrice').value);
    if (!Number.isFinite(top) || !Number.isFinite(bottom) || top <= bottom) {
      message.textContent = 'Top price must be greater than bottom price.';
      return;
    }
    if (!window.LisaAndroid) {
      message.textContent = 'Price calibration is available in the Android app.';
      return;
    }

    LisaAndroid.setPriceAxis(top, bottom, $('pricePrefix').value.trim());
    if (latestChartData) LisaAndroid.reanalyzeChart();
    else message.textContent = 'Price axis saved. It will be used in the next live frame or selected-image analysis.';
  });

  function field(text, key) {
    const match = text.match(new RegExp(`^${key}\\s*:\\s*(.+)$`, 'im'));
    return match ? match[1].trim() : '—';
  }

  function valueFor(keys) {
    for (const key of keys) {
      const match = latest.match(new RegExp(`(?:^|[|\\n])\\s*${key}(?:\\s*\\([^)]*\\))?\\s*:\\s*([^|\\n]+)`, 'i'));
      if (!match) continue;
      const value = Number(match[1].replace(/[^0-9.+-]/g, ''));
      if (Number.isFinite(value)) return value;
    }
    return null;
  }

  function clearSelectedChart() {
    latestChartData = '';
    $('chartPreview').hidden = true;
    const canvas = $('chartImage');
    const overlay = $('chartImageOverlay');
    canvas.width = 0;
    canvas.height = 0;
    overlay.width = 0;
    overlay.height = 0;
  }

  function drawSelectedChart() {
    if (!latestChartData) return;
    const image = new Image();
    image.onload = () => {
      const canvas = $('chartImage');
      const overlay = $('chartImageOverlay');
      const scale = Math.min(1, 960 / image.width);
      canvas.width = Math.round(image.width * scale);
      canvas.height = Math.round(image.height * scale);
      overlay.width = canvas.width;
      overlay.height = canvas.height;
      $('chartPreview').hidden = false;
      canvas.getContext('2d').drawImage(image, 0, 0, canvas.width, canvas.height);

      const top = Number($('topPrice').value);
      const bottom = Number($('bottomPrice').value);
      if (!Number.isFinite(top) || !Number.isFinite(bottom) || top <= bottom) return;

      const context = overlay.getContext('2d');
      const levels = [
        { label: 'Entry', value: valueFor(['Buy Entry', 'Sell Entry']), color: '#2563eb' },
        { label: 'Stop loss', value: valueFor(['SL']), color: '#dc2626' },
        { label: 'Target 1', value: valueFor(['TP1']), color: '#159957' },
        { label: 'Target 2', value: valueFor(['TP2']), color: '#0f766e' },
      ];

      levels.forEach((level) => {
        if (level.value === null || level.value < bottom || level.value > top) return;
        const y = ((top - level.value) / (top - bottom)) * canvas.height;
        context.strokeStyle = level.color;
        context.lineWidth = Math.max(2, canvas.width / 500);
        context.beginPath();
        context.moveTo(0, y);
        context.lineTo(canvas.width, y);
        context.stroke();

        const label = `${level.label} ${level.value.toFixed(2)}`;
        context.font = 'bold 12px system-ui';
        const labelWidth = context.measureText(label).width + 14;
        const labelX = Math.max(0, canvas.width - labelWidth);
        const labelY = Math.max(0, y - 18);
        context.fillStyle = level.color;
        context.fillRect(labelX, labelY, labelWidth, 18);
        context.fillStyle = '#fff';
        context.fillText(label, labelX + 7, Math.max(13, y - 5));
      });
    };
    image.src = `data:image/jpeg;base64,${latestChartData}`;
  }

  function update(summary, chartData) {
    latest = String(summary || 'No analysis received.');
    if (chartData) {
      latestChartData = chartData;
      drawSelectedChart();
    }
    $('analysis').textContent = latest;
    $('candles').textContent = field(latest, 'Candle-like marks');
    $('trend').textContent = field(latest, 'Trend').replace(' pixel trend', '');
    $('rsi').textContent = field(latest, 'RSI14');
    $('ema').textContent = field(latest, 'EMA20');
    message.textContent = 'Latest local analysis. Pixel-based estimates are experimental, not live market prices.';
    draw();
  }

  window.LisaDashboard = {
    onAnalysis: update,
    onImageAnalysisStarted: () => {
      message.textContent = 'Analyzing the selected image on this device…';
    },
    onCaptureState: (on) => {
      setStatus(on);
      if (on) clearSelectedChart();
      message.textContent = on ? 'Screen capture is active.' : 'Screen capture stopped.';
    },
    onOverlayPermissionState: updateOverlayPermission,
    onOverlayPermissionUnavailable: () => {
      overlayPermissionStatus.textContent = 'Android did not open overlay settings. Use selected-image analysis instead; the app will not bypass device security.';
      overlayPermissionStatus.className = 'permission-state not-granted';
    },
  };

  function draw() {
    const canvas = $('projection');
    const rect = canvas.getBoundingClientRect();
    const dpr = window.devicePixelRatio || 1;
    if (!rect.width) return;
    canvas.width = Math.round(rect.width * dpr);
    canvas.height = Math.round(rect.height * dpr);
    const context = canvas.getContext('2d');
    context.scale(dpr, dpr);
    const width = rect.width;
    const height = rect.height;

    context.strokeStyle = '#263b52';
    context.lineWidth = 1;
    for (let index = 1; index < 5; index++) {
      const y = (height * index) / 5;
      context.beginPath();
      context.moveTo(0, y);
      context.lineTo(width, y);
      context.stroke();
    }

    const trend = field(latest, 'Trend').toLowerCase();
    const bias = trend.includes('upward') ? 1 : trend.includes('downward') ? -1 : 0;
    const paths = [
      { color: '#42d69a', end: height * 0.22 - bias * 0.04 * height },
      { color: '#ff7181', end: height * 0.78 - bias * 0.04 * height },
      { color: '#77aaff', end: height * 0.5 },
    ];
    paths.forEach((path, index) => {
      context.beginPath();
      context.strokeStyle = path.color;
      context.lineWidth = 2.2;
      context.setLineDash(index === 2 ? [5, 5] : []);
      context.moveTo(10, height * 0.52);
      for (let step = 1; step <= 5; step++) {
        const x = 10 + ((width - 20) * step) / 5;
        const y = height * 0.52 + ((path.end - height * 0.52) * step) / 5 + Math.sin(step * 1.7 + index) * 5;
        context.lineTo(x, y);
      }
      context.stroke();
    });
    context.setLineDash([]);
    context.fillStyle = '#91a5bd';
    context.font = '10px system-ui';
    context.fillText('SCENARIO PATHS · NOT A PRICE FORECAST', 10, 14);
  }

  window.addEventListener('resize', draw);
  draw();
  if (window.LisaAndroid) {
    setStatus(!!LisaAndroid.isCaptureActive());
    updateOverlayPermission(!!LisaAndroid.hasOverlayPermission());
  }
})();
