(() => {
  const $ = (id) => document.getElementById(id);
  const status = $('connection');
  const message = $('message');
  const overlayPermissionStatus = $('overlayPermissionStatus');
  const marketMessage = $('marketMessage');
  const marketStatus = $('marketStatus');
  let active = false;
  let latest = '';
  let latestChartData = '';
  let latestMarketBars = [];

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

  $('marketProvider').addEventListener('change', () => {
    const symbol = $('marketSymbol');
    if ($('marketProvider').value === 'binance' && symbol.value === '^NSEI') symbol.value = 'BTCUSDT';
    else if ($('marketProvider').value === 'yahoo' && symbol.value === 'BTCUSDT') symbol.value = '^NSEI';
  });

  function fetchOnlineMarket() {
    const provider = $('marketProvider').value;
    const symbol = $('marketSymbol').value.trim();
    if (!symbol) {
      marketMessage.textContent = 'Enter a ticker or crypto pair first.';
      return;
    }
    if (!window.LisaAndroid) {
      marketMessage.textContent = 'Online data is available in the Android APK.';
      return;
    }
    marketStatus.textContent = 'FETCHING…';
    marketMessage.textContent = `Requesting public ${provider === 'binance' ? 'Binance' : 'Yahoo Finance'} candle data…`;
    LisaAndroid.analyzeOnlineMarket(provider, symbol);
  }

  $('fetchMarket').addEventListener('click', fetchOnlineMarket);
  $('marketSymbol').addEventListener('keydown', (event) => {
    if (event.key === 'Enter') fetchOnlineMarket();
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

  function clearOnlineMarket() {
    latestMarketBars = [];
    $('onlineChartCard').hidden = true;
    $('onlinePriceMetric').hidden = true;
    marketStatus.textContent = 'NOT CONNECTED';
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

  function update(summary, chartData, statusMessage) {
    latest = String(summary || 'No analysis received.');
    const isOnline = latest.includes('ONLINE MARKET DATA');
    if (!isOnline) clearOnlineMarket();
    $('candleMetricTitle').textContent = isOnline ? 'OHLC CANDLES' : 'DETECTED MARKS';
    $('candleMetricHint').textContent = isOnline ? 'From selected public provider' : 'Visible candle-like regions';
    $('trendMetricHint').textContent = isOnline ? 'From provider price candles' : 'Recent pixel-space trend';
    $('rsiMetricHint').textContent = isOnline ? 'Calculated from provider candles' : 'Experimental estimate';
    $('emaMetricHint').textContent = isOnline ? 'Calculated from provider candles' : 'Pixel-space estimate';
    $('onlinePriceMetric').hidden = !isOnline;
    $('onlinePrice').textContent = isOnline ? field(latest, 'Latest price') : '—';
    if (chartData) {
      latestChartData = chartData;
      drawSelectedChart();
    }
    $('analysis').textContent = latest;
    $('candles').textContent = field(latest, 'Candle-like marks');
    $('trend').textContent = field(latest, 'Trend').replace(' pixel trend', '');
    $('rsi').textContent = field(latest, 'RSI14');
    $('ema').textContent = field(latest, 'EMA20');
    message.textContent = statusMessage || 'Latest local analysis. Pixel-based estimates are experimental, not live market prices.';
    draw();
  }

  function drawOnlineChart(bars) {
    if (!bars.length) return;
    const canvas = $('marketChart');
    const rect = canvas.getBoundingClientRect();
    const dpr = window.devicePixelRatio || 1;
    if (!rect.width) return;

    canvas.width = Math.round(rect.width * dpr);
    canvas.height = Math.round(rect.height * dpr);
    const context = canvas.getContext('2d');
    context.scale(dpr, dpr);
    const width = rect.width;
    const height = rect.height;
    const left = 8;
    const right = 74;
    const top = 14;
    const bottom = 22;
    const plotWidth = width - left - right;
    const plotHeight = height - top - bottom;
    const levels = [
      { label: 'Entry', value: valueFor(['Buy Entry', 'Sell Entry']), color: '#2563eb' },
      { label: 'Stop', value: valueFor(['SL']), color: '#dc2626' },
      { label: 'TP1', value: valueFor(['TP1']), color: '#159957' },
      { label: 'TP2', value: valueFor(['TP2']), color: '#0f766e' },
    ].filter((level) => level.value !== null);
    const minPrice = Math.min(...bars.map((bar) => bar[2]), ...levels.map((level) => level.value));
    const maxPrice = Math.max(...bars.map((bar) => bar[1]), ...levels.map((level) => level.value));
    const padding = Math.max((maxPrice - minPrice) * 0.06, Math.abs(maxPrice) * 0.0001);
    const floor = minPrice - padding;
    const ceiling = maxPrice + padding;
    const yFor = (price) => top + ((ceiling - price) / (ceiling - floor)) * plotHeight;

    context.font = '10px ui-monospace, monospace';
    context.textAlign = 'right';
    context.strokeStyle = '#263b52';
    context.fillStyle = '#91a5bd';
    context.lineWidth = 1;
    for (let index = 0; index <= 4; index++) {
      const y = top + (plotHeight * index) / 4;
      const price = ceiling - ((ceiling - floor) * index) / 4;
      context.beginPath();
      context.moveTo(left, y);
      context.lineTo(left + plotWidth, y);
      context.stroke();
      context.fillText(price.toFixed(price >= 1000 ? 0 : 2), width - 5, y + 3);
    }

    const slot = plotWidth / bars.length;
    const bodyWidth = Math.max(1.5, Math.min(9, slot * 0.62));
    bars.forEach(([open, high, low, close], index) => {
      const x = left + slot * (index + 0.5);
      const color = close >= open ? '#42d69a' : '#ff7181';
      context.strokeStyle = color;
      context.fillStyle = color;
      context.beginPath();
      context.moveTo(x, yFor(high));
      context.lineTo(x, yFor(low));
      context.stroke();
      const bodyTop = Math.min(yFor(open), yFor(close));
      const bodyHeight = Math.max(1.5, Math.abs(yFor(open) - yFor(close)));
      context.fillRect(x - bodyWidth / 2, bodyTop, bodyWidth, bodyHeight);
    });

    levels.forEach((level) => {
      if (level.value === null || level.value < floor || level.value > ceiling) return;
      const y = yFor(level.value);
      context.strokeStyle = level.color;
      context.setLineDash([4, 3]);
      context.beginPath();
      context.moveTo(left, y);
      context.lineTo(left + plotWidth, y);
      context.stroke();
      context.setLineDash([]);
      context.textAlign = 'left';
      context.fillStyle = level.color;
      context.fillText(`${level.label} ${level.value.toFixed(level.value >= 1000 ? 0 : 2)}`, left + 3, Math.max(top + 10, y - 3));
    });
  }

  window.LisaDashboard = {
    onAnalysis: update,
    onMarketLoading: (symbol) => {
      marketStatus.textContent = 'FETCHING…';
      marketMessage.textContent = `Loading online candles for ${symbol}…`;
    },
    onMarketError: (error) => {
      marketStatus.textContent = latestMarketBars.length ? 'LAST DATA · REFRESH FAILED' : 'UNAVAILABLE';
      marketMessage.textContent = `${error}${latestMarketBars.length ? ' Previous successful analysis is still shown.' : ''}`;
    },
    onOverlayStatus: (statusText) => {
      message.textContent = statusText;
    },
    onMarketAnalysis: (summary, symbol, provider, bars) => {
      clearSelectedChart();
      latestMarketBars = Array.isArray(bars) ? bars.filter((bar) =>
        Array.isArray(bar) && bar.length === 4 && bar.every((value) => Number.isFinite(Number(value)))
      ).map((bar) => bar.map(Number)) : [];
      latest = String(summary || 'No online analysis received.');
      $('onlineChartCard').hidden = latestMarketBars.length === 0;
      $('onlineChartTitle').textContent = `${symbol} · ${latestMarketBars.length} candles`;
      marketStatus.textContent = 'PUBLIC DATA';
      marketMessage.textContent = `Fetched ${latestMarketBars.length} candles from ${provider}. Check the timestamp in Analysis details.`;
      update(latest, null, `Online public data from ${provider}. Quotes may be delayed.`);
      drawOnlineChart(latestMarketBars);
    },
    onImageAnalysisStarted: () => {
      message.textContent = 'Analyzing the selected image on this device…';
    },
    onCaptureState: (on) => {
      setStatus(on);
      if (on) {
        clearSelectedChart();
        clearOnlineMarket();
        message.textContent = 'Screen capture is active. Without overlay permission, return here to view the latest analysis.';
      }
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
  window.addEventListener('resize', () => drawOnlineChart(latestMarketBars));
  draw();
  if (window.LisaAndroid) {
    setStatus(!!LisaAndroid.isCaptureActive());
    updateOverlayPermission(!!LisaAndroid.hasOverlayPermission());
  }
})();
