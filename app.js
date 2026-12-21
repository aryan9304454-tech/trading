(() => {
  const $ = id => document.getElementById(id);
  const status = $('connection'), message = $('message');
  let active = false, latest = '';
  function setStatus(on){active=!!on;status.className='status '+(active?'active':'stopped');status.innerHTML='<i></i> '+(active?'CAPTURING':'STOPPED');}
  $('overlayBtn').addEventListener('click',()=>{ if(window.LisaAndroid) LisaAndroid.requestOverlayPermission(); else message.textContent='Native Android bridge unavailable.'; });
  $('startBtn').addEventListener('click',()=>{ if(window.LisaAndroid) LisaAndroid.startCapture(); else message.textContent='Open this dashboard inside the Lisa Trade AI Android app.'; });
  $('stopBtn').addEventListener('click',()=>{ if(window.LisaAndroid) LisaAndroid.stopCapture(); setStatus(false); message.textContent='Capture stop requested.'; });
  function field(text,key){const m=text.match(new RegExp('^'+key+'\\s*:\\s*(.+)$','im'));return m?m[1].trim():'—';}
  function update(summary){latest=String(summary||'No analysis received.');$('analysis').textContent=latest;
    $('candles').textContent=field(latest,'Candle-like marks');$('trend').textContent=field(latest,'Trend').replace(' pixel trend','');$('rsi').textContent=field(latest,'RSI14');$('ema').textContent=field(latest,'EMA20');
    message.textContent='Latest local frame analysed. Results are experimental screen-pixel estimates.';draw();}
  window.LisaDashboard={onAnalysis:update,onCaptureState:on=>{setStatus(on);message.textContent=on?'Screen capture is active.':'Screen capture stopped.';}};
  function draw(){const canvas=$('projection'),rect=canvas.getBoundingClientRect(),dpr=window.devicePixelRatio||1;if(!rect.width)return;canvas.width=Math.round(rect.width*dpr);canvas.height=Math.round(rect.height*dpr);const c=canvas.getContext('2d');c.scale(dpr,dpr);const w=rect.width,h=rect.height;
    c.strokeStyle='#263b52';c.lineWidth=1;for(let i=1;i<5;i++){let y=h*i/5;c.beginPath();c.moveTo(0,y);c.lineTo(w,y);c.stroke();}
    const trend=field(latest,'Trend').toLowerCase();let bias=trend.includes('upward')?1:trend.includes('downward')?-1:0;
    const paths=[{color:'#42d69a',end: h*.22-(bias*.04*h)},{color:'#ff7181',end:h*.78-(bias*.04*h)},{color:'#77aaff',end:h*.5}];
    paths.forEach((p,i)=>{c.beginPath();c.strokeStyle=p.color;c.lineWidth=2.2;c.setLineDash(i===2?[5,5]:[]);c.moveTo(10,h*.52);for(let j=1;j<=5;j++){const x=10+(w-20)*j/5;const y=h*.52+(p.end-h*.52)*j/5+Math.sin(j*1.7+i)*5;c.lineTo(x,y);}c.stroke();});c.setLineDash([]);
    c.fillStyle='#91a5bd';c.font='10px system-ui';c.fillText('SCENARIO PATHS · NOT A PRICE FORECAST',10,14);
  }
  window.addEventListener('resize',draw);draw();
  if(window.LisaAndroid){setStatus(!!LisaAndroid.isCaptureActive());}
})();
