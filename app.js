/* Sky Sports TV for Samsung: a guide to the Sky Sports channels. Choosing one opens its page on skysports.com. */
(function(){
var VAPI='https://spark-prod-gb.gnp.cloud.virgintvgo.virginmedia.com/eng/web/linear-service/v2/channels?language=en&productClass=Orion-DASH&platform=web&cityId=240969';
var VEPG='https://staticqbr-prod-gb.gnp.cloud.virgintvgo.virginmedia.com/eng/web/epg-service-lite/gb/en/events/segments/';
var SLUGS=[[/main ?event/i,'sky-sports-main-event','Main Event'],[/\bpl\b|premier/i,'sky-sports-premier-league','Premier League'],[/football/i,'sky-sports-football','Football'],[/cricket/i,'sky-sports-cricket','Cricket'],[/golf/i,'sky-sports-golf','Golf'],[/f1/i,'sky-sports-f1','F1'],[/tennis/i,'sky-sports-tennis','Tennis'],[/nfl/i,'sky-sports-nfl','NFL'],[/racing/i,'sky-sports-racing','Racing'],[/news/i,'sky-sports-news','News'],[/mix/i,'sky-sports-mix','Mix'],[/\+|plus/i,'sky-sports-plus','+']];
var view=document.getElementById('view'),chans=[],grid=[],r=0,c=0,lit=null,toast,timer;
function el(t,cls,html,p){var e=document.createElement(t);if(cls)e.className=cls;if(html!=null)e.innerHTML=html;(p||view).appendChild(e);return e}
function esc(s){return String(s||'').replace(/[&<>"]/g,function(x){return{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[x]})}
function say(t){if(!toast)toast=el('div','',null,document.body),toast.id='toast';toast.textContent=t;toast.style.display='block';clearTimeout(timer);timer=setTimeout(function(){toast.style.display='none'},6000)}
function json(u){return fetch(u,{cache:'no-store'}).then(function(x){if(!x.ok)throw new Error('HTTP '+x.status);return x.json()})}
function store(k,v){try{if(v===undefined)return JSON.parse(localStorage.getItem(k));localStorage.setItem(k,JSON.stringify(v))}catch(e){return null}}
function now(){return Date.now()/1000}
function hhmm(t){var d=new Date(t*1000);return('0'+d.getHours()).slice(-2)+':'+('0'+d.getMinutes()).slice(-2)}
function when(e){var d=new Date(e.s*1000);return d.toDateString()===new Date().toDateString()?hhmm(e.s):['Sun','Mon','Tue','Wed','Thu','Fri','Sat'][d.getDay()]+' '+hhmm(e.s)}

/* ---- listings (Virgin TV's public guide, 6 hours at a time) ---- */
function segKey(t){var d=new Date(t*1000);return d.getUTCFullYear()+('0'+(d.getUTCMonth()+1)).slice(-2)+('0'+d.getUTCDate()).slice(-2)+('0'+d.getUTCHours()).slice(-2)+'0000'}
function fetchGuide(){
  return json(VAPI).then(function(j){
    var seen={},by={},list=[];
    (Array.isArray(j)?j:j.channels||[]).filter(function(x){return!x.isHidden&&x.logicalChannelNumber<850&&/^sky ?sports?/i.test(x.name)&&!/duplicate|uhd|ultra|box office/i.test(x.name)})
    .sort(function(a,b){return a.logicalChannelNumber-b.logicalChannelNumber}).forEach(function(x){
      var rest=x.name.replace(/^sky ?sports? ?/i,''),m=SLUGS.filter(function(s){return s[0].test(rest)})[0];
      if(!m||seen[m[1]])return;seen[m[1]]=1;list.push(by[x.id]={name:'Sky Sports '+m[2],url:'https://www.skysports.com/watch/'+m[1],num:x.logicalChannelNumber,events:[]})});
    var first=Math.floor(now()/21600)*21600,asks=[];
    for(var i=0;i<6;i++)asks.push(json(VEPG+segKey(first+i*21600)).catch(function(){return{entries:[]}}));
    return Promise.all(asks).then(function(segs){
      segs.forEach(function(s){(s.entries||[]).forEach(function(en){var ch=by[en.channelId];if(!ch)return;
        (en.events||[]).forEach(function(e){if(ch.events.some(function(x){return x.s===e.startTime}))return;
          ch.events.push({s:e.startTime,e:e.endTime,t:e.title,sub:e.seriesName&&e.seriesName!==e.title?e.seriesName:''})})})});
      list.forEach(function(ch){ch.events.sort(function(a,b){return a.s-b.s})});
      if(!list.some(function(ch){return ch.events.length}))throw new Error('No listings came back');
      return list})})}
/* Live football: each match once, from the first channel showing it */
function football(){
  var seen={},out=[],end=new Date();end.setHours(23,59,59,0);
  chans.forEach(function(ch){ch.events.forEach(function(e){
    var all=e.t+' '+e.sub;
    if(e.e<now()||e.s>end/1000||!/^live/i.test(e.t)||!/ v /i.test(e.sub)||!/football|premier|efl|championship|league|fa cup|carabao|uefa|liga|serie a|bundesliga|wsl/i.test(all)||/nfl|cricket|rugby|netball|darts|hockey/i.test(all))return;
    var k=e.sub+e.s;if(!seen[k]){seen[k]=1;out.push({e:e,ch:ch})}})});
  return out.sort(function(a,b){return a.e.s-b.e.s})}

/* ---- opening a channel: the TV may only accept one of these, so you can switch ---- */
var OP='http://tizen.org/appcontrol/operation/';
var WAYS=[
  {name:'TV web browser',go:function(u,no){launch('view',u,null,'org.tizen.browser',no)}},
  {name:'TV web browser (2)',go:function(u,no){launch('default',null,[new tizen.ApplicationControlData('url',[u])],'org.tizen.browser',no)}},
  {name:'Let the TV choose',go:function(u,no){launch('view',u,null,null,no)}},
  {name:'Inside this app',go:function(u){location.href=u}}];
function launch(op,uri,data,id,no){try{tizen.application.launchAppControl(new tizen.ApplicationControl(OP+op,uri,null,null,data||[]),id,function(){},no)}catch(e){no(e)}}
function way(){return(store('way')||0)%WAYS.length}
function open_(url,name){var w=WAYS[way()];say('Opening '+name+' – '+w.name+'…');
  w.go(url,function(){say('The TV refused “'+w.name+'”. Choose “Way to open” at the top to try the next one.')})}
function watch(ch,e){if(e&&e.s>now()+600){say(e.t+(e.sub?' – '+e.sub:'')+' starts '+when(e)+' on '+ch.name);return}open_(ch.url,ch.name)}

/* ---- screen ---- */
function row(cells,cls){var box=el('div','row'+(cls?' '+cls:''),''),list=cells.map(function(x){return{el:el('div',x.cls||'',x.html,box),go:x.go,key:x.key}});list.box=box;list.pos=0;grid.push(list);return list}
function card(ch,e,showChan){var on=e.s<=now()&&e.e>now(),live=/^live:? */i.test(e.t),title=e.t.replace(/^live:? */i,''),main=e.sub||title;
  return{cls:'card',key:ch.num+':'+e.s,go:function(){watch(ch,e)},html:'<small>'+(live&&on?'<i class="live">LIVE</i>':'')+(on?'Now · until '+hhmm(e.e):when(e))+(showChan?' · '+esc(ch.name.replace('Sky Sports ','')):'')+'</small><b>'+esc(main)+'</b><span>'+esc(e.sub?title:live?'Live':'')+'</span>'+(on?'<div class="bar" style="width:'+Math.min(100,(now()-e.s)/(e.e-e.s)*100)+'%"></div>':'')}}
function draw(){
  var old=grid[r]&&grid[r][c],oldKey=old&&old.key,oldRow=r;
  view.innerHTML='';grid=[];lit=null;
  el('h1','','Sky Sports TV');
  row([{html:'Way to open: '+(way()+1)+' of '+WAYS.length+' – '+WAYS[way()].name,key:'way',go:function(){store('way',way()+1);draw();say('Now using: '+WAYS[way()].name)}},
       {html:'Sign in to Sky Sports',key:'sign',go:function(){open_(chans[0].url,'Sky Sports sign-in')}},
       {html:'Refresh',key:'ref',go:refresh}],'btns');
  var f=football();
  if(f.length){el('h2','','Football today');row(f.map(function(x){return card(x.ch,x.e,true)}))}
  chans.forEach(function(ch){var ev=ch.events.filter(function(e){return e.e>now()}).slice(0,16);if(!ev.length)return;
    el('h2','',esc(ch.name)+'<small>'+ch.num+'</small>');row(ev.map(function(e){return card(ch,e,false)}))});
  r=Math.min(oldRow,grid.length-1);
  var at=grid[r].map(function(x){return x.key}).indexOf(oldKey);c=at<0?0:at;grid[r].pos=c;focus()}
function focus(){if(lit)lit.classList.remove('focus');if(!grid.length)return;
  r=Math.max(0,Math.min(r,grid.length-1));c=Math.max(0,Math.min(c,grid[r].length-1));grid[r].pos=c;
  lit=grid[r][c].el;lit.classList.add('focus');
  var box=grid[r].box,x=lit.offsetLeft-box.offsetLeft;
  if(x<box.scrollLeft)box.scrollLeft=x-4;else if(x+lit.offsetWidth>box.scrollLeft+box.clientWidth)box.scrollLeft=x+lit.offsetWidth-box.clientWidth+4;
  if(r<2)view.scrollTop=0;else lit.scrollIntoView({block:'nearest'})}
function refresh(){if(!chans.length){view.innerHTML='';grid=[];el('div','center','Loading the guide…')}
  fetchGuide().then(function(list){chans=list;store('guide',list);draw()}).catch(function(e){
    if(chans.length){say('Couldn’t update the guide. Showing the saved one.');return}
    view.innerHTML='';grid=[];el('div','center','Could not load the guide: '+esc(e.message));row([{html:'Try again',go:refresh}],'btns');focus()})}
document.addEventListener('keydown',function(e){var k=e.keyCode;
  if(k===37)c--;else if(k===39)c++;else if(k===38||k===40){r=Math.max(0,Math.min(grid.length-1,r+(k===38?-1:1)));c=grid[r]?grid[r].pos:0}
  else if(k===13){if(grid[r]&&grid[r][c])grid[r][c].go();e.preventDefault();return}
  else if(k===10009){try{tizen.application.getCurrentApplication().exit()}catch(x){}return}
  else return;
  e.preventDefault();focus()});
var saved=store('guide');
if(saved&&saved.some(function(ch){return ch.events.some(function(e){return e.e>now()})})){chans=saved;draw()}
refresh();
setInterval(function(){if(!document.hidden&&chans.length)draw()},60000);
setInterval(function(){if(!document.hidden)refresh()},18e5);
})();
