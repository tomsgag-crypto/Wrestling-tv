var RAW='https://raw.githubusercontent.com/tomsgag-crypto/Wrestling-tv/stremio-tv/', PAGES='https://tomsgag-crypto.github.io/Wrestling-tv/';
var API='https://api.strem.io/api/', LINK='https://link.stremio.com/api/v2/', CINE='https://v3-cinemeta.strem.io/meta/';
var view=document.getElementById('view'), osd=document.getElementById('osd'), player=document.getElementById('player');
var CATS='https://cinemeta-catalogs.strem.io/top/catalog/', items=[], nav='home', cache={}, sortMode=0, sizeBand=0;
var typing=null;
var key=localStorage.getItem('authKey'), addons=[], stack=[], grid=[], r=0, c=0, playing=false, timer, screenId=0;

var NAVS=['home','movie','series','live','search','looks','who'];
/* Profiles share one Stremio sign-in. The first one ('') is the account itself; any others keep their
   own library, Continue Watching and lists on this device and never write to the account */
var who='', choosing=false;
try{who=localStorage.getItem('profile')||''}catch(e){}
function profiles(){var l;try{l=JSON.parse(localStorage.getItem('profiles'))}catch(e){}return l&&l.length?l:[{id:'',name:'Main'}]}
function whoName(){var p=profiles().filter(function(x){return x.id===who})[0];return p?p.name:'Main'}
if(!profiles().some(function(x){return x.id===who}))who='';
function pk(k){return who?k+':'+who:k}
function localStore(method,body){var k=pk('items'),all=[];try{all=JSON.parse(localStorage.getItem(k))||[]}catch(e){}
  if(method==='datastoreGet')return Promise.resolve(body.all?all:all.filter(function(i){return body.ids.indexOf(i._id)>=0}));
  body.changes.forEach(function(i){var n=all.findIndex(function(x){return x._id===i._id});if(n<0)all.push(i);else all[n]=i});
  try{localStorage.setItem(k,JSON.stringify(all))}catch(e){return Promise.reject(new Error('Storage full'))}
  return Promise.resolve({success:true})}
function esc(s){return String(s==null?'':s).replace(/[&<>"]/g,function(m){return{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[m]})}
function json(url,opt,ms){return new Promise(function(ok,no){var t=setTimeout(function(){no(new Error('Timed out'))},ms||15000);
  fetch(url,opt).then(function(x){if(!x.ok)throw new Error('HTTP '+x.status);return x.json()}).then(function(j){clearTimeout(t);ok(j)},function(e){clearTimeout(t);no(e)})})}
function api(method,body){if(who&&/^datastore/.test(method))return localStore(method,body);body.authKey=key;return json(API+method,{method:'POST',body:JSON.stringify(body)}).then(function(j){
  if(j.error){var e=new Error(j.error.message);e.code=j.error.code;throw e}return j.result})}

/* focus: grid is a list of rows of {el, go} */
var lit=null,TOUCH=!!window.Native;
function focus(){focus_();paintStage()}
function focus_(){if(lit){lit.classList.remove('focus');lit=null}
  if(!grid.length)return;r=Math.max(0,Math.min(r,grid.length-1));if(grid[r].more)grid[r].more(c+(look()==='video'?40:14));c=Math.max(0,Math.min(c,grid[r].length-1));
  var cell=grid[r][c];lit=cell.el;lit.classList.add('focus');
  var hero_=!TOUCH&&!!HERO[look()]&&!playing&&!!view.querySelector('.card')&&!view.querySelector('.hero');document.body.classList.toggle('spot',hero_);
  if(hero_){var f=lit._film;if(!f&&spotKey===null){var first=view.querySelector('.card:not(.big)')||view.querySelector('.card');f=first&&first._film}if(f)showSpot(spotOf(f))}if(!TOUCH){cell.el.scrollIntoView({block:'nearest',inline:'nearest'});if(r===0)view.scrollTop=0}if(cell.on)cell.on()}
function el(tag,cls,html,parent){var e=document.createElement(tag);e.className=cls;e.innerHTML=html;(parent||view).appendChild(e);return e}
function show(fn){screenId++;spotKey=null;document.body.classList.remove('spot');typing=null;view.onfocusmove=null;view.innerHTML='';view.scrollTop=0;grid=[];r=0;c=0;fn();focus()}
function open_(fn){var s=stack[stack.length-1];if(s){s.r=r;s.c=c;if(TOUCH)s.scroll=scrolled();s.mem=grid.map(function(x){return x.pos})}stack.push({fn:fn});show(fn)}
function back(){if(stack.length<2){try{tizen.application.getCurrentApplication().exit()}catch(e){}return}
  stack.pop();var s=stack[stack.length-1];s.back=true;show(s.fn);if(!s.async){(s.mem||[]).forEach(function(v,i){if(grid[i])grid[i].pos=v});r=s.r||0;c=s.c||0;focus()}s.back=false;if(TOUCH&&s.scroll){scrollBack(s.scroll);var id=screenId;[350,1200].forEach(function(ms){setTimeout(function(){if(id===screenId)scrollBack(s.scroll)},ms)})}}
/* on a touch screen, Back returns you to the spot you had scrolled to */
function scrolled(){return{top:view.scrollTop,rows:[].map.call(view.querySelectorAll('.row'),function(x){return[x.scrollLeft,x.children.length]})}}
function scrollBack(s){[].forEach.call(view.querySelectorAll('.row'),function(box,i){var was=s.rows[i];if(!was||!was[0])return;
  grid.forEach(function(row){if(row.more&&row[0]&&row[0].el.parentNode===box)row.more(was[1])});box.scrollLeft=was[0]});view.scrollTop=s.top}
/* each row remembers where you were in it; a row you haven't visited starts at its first title */
function move(d){var to=r+d;if(to<0||to>=grid.length)return;if(grid[r])grid[r].pos=c;r=to;var row=grid[r],first=row[0].el;
  if(r===0&&stack.length===1&&first.parentNode.classList.contains('nav'))c=NAVS.indexOf(nav);
  else if(row.pos!==undefined)c=row.pos;
  else if(first.classList.contains('card'))c=0;
  focus()}
function message(t){el('div','center',esc(t))}
function line(text,go){var e=el('div','line',esc(text));grid.push([{el:e,go:go}])}

function signIn(){key=null;localStorage.removeItem('authKey');localStorage.removeItem('home');localStorage.removeItem('live');stack=[];open_(function(){
  var id=screenId;message('Getting a sign-in code…');
  json(LINK+'create?type=Create').then(function(j){
    if(id!==screenId)return;var d=j.result;
    view.innerHTML='<div class="center">Scan this with your phone and sign in to Stremio<br><img src="'+esc(d.qrcode)+'"><br>or go to '+esc(d.link)+'<br>Code: <b>'+esc(d.code)+'</b></div>';
    (function poll(){if(id!==screenId)return;
      json(LINK+'read?type=Read&code='+encodeURIComponent(d.code)).then(function(x){
        if(x.result&&x.result.authKey){key=x.result.authKey;localStorage.setItem('authKey',key);load()}else setTimeout(poll,3000)
      },function(){setTimeout(poll,3000)})})();
  }).catch(function(e){view.innerHTML='';message('Could not get a code: '+e.message+'. Close the app and try again.')})})}

function start(){section('home');r=grid.length>2?1:0;c=0;focus()}
function load(){var old=stored(pk('home')),mineId=who;stack=[];choosing=false;
  if(old){addons=old.addons;items=old.items;start();touched=false}else show(function(){message('Loading your library…')});
  Promise.all([api('addonCollectionGet',{update:true}),api('datastoreGet',{collection:'libraryItem',ids:[],all:true})]).then(function(res){
    if(mineId!==who)return;
    var fresh={addons:res[0].addons||[],items:res[1]||[]},changed=!old||JSON.stringify(fresh)!==JSON.stringify(old);
    addons=fresh.addons;items=fresh.items;keep(pk('home'),fresh);
    if(!old)start();else if(changed&&!touched&&!playing&&nav==='home'&&stack.length===1)start();
    setTimeout(warm,4000);setTimeout(checkNew,2000)
  }).catch(function(e){if(mineId!==who)return;if(e.code===1){signIn();return}
    if(old){say('Couldn’t refresh your library. Showing the saved one.');return}
    show(function(){message('Could not load: '+e.message);line('Try again',load);line('Sign in again',signIn)})})}
/* get Films and TV Shows ready before you ask for them */
function warm(){if(playing){setTimeout(warm,60000);return}
  var next=['movie','series'].filter(function(t){var x=stored('rows-'+t);return!x||Date.now()-x.at>36e5})[0];
  if(next)fetchRows(next,function(){},true).then(function(){setTimeout(warm,1500)},function(){})}
function navBar(){var box=el('div','nav',''),cells=[];
  [['home','Home'],['movie','Films'],['series','TV Shows'],['live','Live'],['search','Search'],['looks','Looks'],['who','\ud83d\udc64 '+whoName()]].forEach(function(n){
    var b=el('div','btn'+(nav===n[0]?' on':''),esc(n[1]),box);cells.push({el:b,go:function(){section(n[0])}})});
  grid.push(cells)}
function section(n){if(choosing)return;nav=n;stack=[];open_(n==='who'?whoPage:n==='home'?home:n==='live'?live:n==='search'?searchPage:n==='looks'?looksPage:function(){genres(n)});
  c=NAVS.indexOf(n);focus();
  if(n==='search'&&!query)open_(searchBox)}
function when(i){return Date.parse((i.state&&i.state.lastWatched)||i._mtime||0)||0}
function progress(s){return s&&s.timeOffset>0&&s.duration>0?'<span class="prog"><i style="width:'+Math.min(100,s.timeOffset/s.duration*100)+'%"></i></span>':''}
function cardRow(title,list,go){if(!list.length)return;el('h2','',esc(title));var box=el('div','row',''),cells=[];
  var all=list.slice(0,100);
  cells.more=function(upto){while(cells.length<Math.min(upto,all.length))(function(i){
    var card=el('div','card',(i.poster?'<img loading="lazy" decoding="async" src="'+esc(i.poster)+'">':'<div class="ph"></div>')+progress(i.state)+'<p>'+esc(i.name)+(i.note?' • '+esc(i.note):'')+'</p>',box);card._film=i;
    cells.push({el:card,go:function(){go(i)}})})(all[cells.length])};
  cells.more(look()==='video'?40:12);grid.push(cells)}
function home(){navBar();touched=false;featured();
  var sorted=items.slice().sort(function(a,b){return when(b)-when(a)});
  function row(title,type,watching){cardRow(title,sorted.filter(function(i){return i.type===type&&
      (watching?(i.state&&i.state.timeOffset>0&&(!i.removed||i.temp)):(!i.removed&&!i.temp))}),function(i){if(watching)resumeLast(i);else choose(i)})}
  cardRow('New Episodes',newEpisodes(),function(i){choose(mine(i))});
  row('Continue Watching - Films','movie',true);row('Continue Watching - TV Shows','series',true);
  row('My Films','movie',false);row('My TV Shows','series',false);
  var own=loadLists();own.forEach(function(l){cardRow(l.name,l.items,function(i){choose(items.filter(function(x){return x._id===i._id})[0]||i)})});
  if(!sorted.length&&!loadLists().length)message('Your library is empty.');
  if(own.length)line('Delete a list',function(){open_(manageLists)});
  if(!who)line('Sign out',signIn)}

/* who's watching */
function useProfile(id){who=id;try{localStorage.setItem('profile',id)}catch(e){}items=[];autoCount=0;nav='home';load()}
function whoCards(){el('h1','','Who\u2019s watching?');
  profiles().forEach(function(p){line((p.id===who?'\u2713  ':'     ')+p.name,function(){useProfile(p.id)})})}
function whoPage(){navBar();whoCards();
  line('+  Add a profile',function(){open_(function(){nameProfile(null)})});
  line('Rename or delete a profile',function(){open_(manageProfiles)});
  el('p','hint','Extra profiles share your Stremio sign-in and add-ons. Their Continue Watching, library and lists are kept on this device only.')}
function startPicker(){choosing=true;nav='home';stack=[];open_(whoCards)}
function nameProfile(p){el('h1','',p?'Rename profile':'Name the new profile');
  var input=el('input','name','');input.maxLength=20;input.value=p?p.name:'';input.placeholder='For example: Sam';
  el('p','hint','Press Done on the keyboard to save, or Back to cancel.');
  typing={input:input,done:function(){var name=input.value.trim();if(!name){back();return}
    var all=profiles();
    if(p){all.forEach(function(x){if(x.id===p.id)x.name=name})}
    else all.push({id:'p'+Date.now(),name:name});
    keep('profiles',all);typing=null;
    if(p){say('Renamed');back()}else useProfile(all[all.length-1].id)}};
  setTimeout(function(){input.focus()},100)}
function manageProfiles(){el('h1','','Rename or delete');
  profiles().forEach(function(p){line('Rename \u201c'+p.name+'\u201d',function(){open_(function(){nameProfile(p)})});
    if(p.id)line('Delete \u201c'+p.name+'\u201d',function(){open_(function(){
      el('h1','',esc('Delete \u201c'+p.name+'\u201d and its history?'));line('No, keep it',back);
      line('Yes, delete this profile',function(){keep('profiles',profiles().filter(function(x){return x.id!==p.id}));
        ['items','home','lists','pick','neweps'].forEach(function(k){try{localStorage.removeItem(k+':'+p.id)}catch(e){}});
        if(who===p.id){useProfile('');return}stack.pop();back()})})})})}

/* genre rows from Stremio's Cinemeta catalogue */
var FILM=['Action','Adventure','Animation','Comedy','Crime','Documentary','Drama','Family','Fantasy','History','Horror','Mystery','Romance','Sci-Fi','Thriller','War','Western'];
var SHOW=['Action','Adventure','Animation','Comedy','Crime','Documentary','Drama','Family','Fantasy','Horror','Mystery','Reality-TV','Romance','Sci-Fi','Thriller'];
var SUBS={
 'Action':['Action Comedy|Action+Comedy','Action Thriller|Action+Thriller','Superheroes|~superhero|super[- ]powers|marvel|batman|superman|avengers|spider-man','Martial Arts|~martial art|kung[- ]fu|karate|samurai|ninja','Spies|~\\bspy\\b|\\bspies\\b|secret agent|\\bcia\\b|\\bmi6\\b'],
 'Comedy':['Romantic Comedy|Romance+Comedy','Family Comedy|Family+Comedy','Crime Comedy|Crime+Comedy','Christmas|~christmas|santa claus','High School & College|~high school|college|teenager'],
 'Horror':['Horror Comedy|Horror+Comedy','Sci-Fi Horror|Horror+Sci-Fi','Zombies|~zombie|undead|infected','Vampires|~vampire|dracula','Slashers & Serial Killers|~serial killer|slasher|masked killer','Ghosts & Possession|~ghost|haunt|possess|demon|exorcis','Monsters|~monster|creature|shark|beast'],
 'Thriller':['Crime Thriller|Crime+Thriller','Mystery Thriller|Mystery+Thriller','Heists|~heist|robbery|bank job','Survival|~surviv|stranded|trapped'],
 'Sci-Fi':['Sci-Fi Adventure|Sci-Fi+Adventure','Space|~\\bspace\\b|planet|galaxy|astronaut','Time Travel|~time travel|time loop|back in time','Aliens|~alien|extraterrestrial','Dystopia & Apocalypse|~dystopi|apocaly|post-war world'],
 'Adventure':['Fantasy Adventure|Fantasy+Adventure','Treasure Hunts|~treasure|expedition|lost city'],
 'Animation':['Animated Family|Animation+Family','Animated Comedy|Animation+Comedy','Animated Action|Animation+Action'],
 'Crime':['Crime Drama|Crime+Drama','Gangsters|~gangster|mafia|\\bmob\\b|cartel','Detectives|~detective|investigat'],
 'Drama':['Romantic Drama|Romance+Drama','True Stories|~true story|true events|real[- ]life','Sport|~boxing|boxer|football|champion|olympic','Courtroom|~courtroom|lawyer|on trial|attorney'],
 'Fantasy':['Magic & Witches|~magic|witch|wizard|sorcer'],
 'War':['World War II|~world war ii|world war 2|wwii|nazi|1939|1944']};
var pending={};
function stored(k){try{return JSON.parse(localStorage.getItem(k))}catch(e){return null}}
function keep(k,v){try{localStorage.setItem(k,JSON.stringify(v))}catch(e){}}
/* show the lists saved last time straight away; fetch newer ones behind the scenes if they are old */
function savedRows(type){var s=stored('rows-'+type);if(s&&!cache[type])cache[type]=s.rows;
  if(s&&Date.now()-s.at>36e5)fetchRows(type,function(){},true).catch(function(){});return cache[type]}
function fetchRows(type,progress,fresh){
  if(cache[type]&&!fresh)return Promise.resolve(cache[type]);
  if(pending[type]){pending[type].tell=progress;return pending[type].p}
  var job=pending[type]={tell:progress};
  var names=['Popular','New','Last'].concat(type==='movie'?FILM:SHOW), jobs=[], got={}, done=0, total;
  names.forEach(function(n){for(var p=0;p<4;p++)jobs.push({n:n,p:p})});total=jobs.length;
  function url(j){var skip=j.p?'skip='+j.p*50:'';
    if(j.n==='Popular')return CATS+type+'/top'+(skip?'/'+skip:'')+'.json';
    if(j.n==='New'||j.n==='Last')return 'https://v3-cinemeta.strem.io/catalog/'+type+'/year/genre='+(new Date().getFullYear()-(j.n==='Last'?1:0))+(skip?'&'+skip:'')+'.json';
    return CATS+type+'/top/genre='+j.n+(skip?'&'+skip:'')+'.json'}
  function worker(){var j=jobs.shift();if(!j)return Promise.resolve();
    return json(url(j),{},20000).then(function(x){got[j.n+j.p]=(x.metas||[]).map(function(m){
      return{id:m.id,name:m.name,poster:m.poster,genres:m.genres||m.genre||[],released:m.released||'',popularity:+m.popularity||0,text:(m.name+' '+(m.description||'')).toLowerCase()}})},function(){})
    .then(function(){job.tell(Math.round(++done/total*100));return worker()})}
  var w=[];for(var i=0;i<8;i++)w.push(worker());
  var brit=[];w.push(json(RAW+'british.json',{},20000).then(function(x){brit=x[type]||[]},function(){}));
  var pinned=[];w.push(json(RAW+'featured.json',{},20000).then(function(x){pinned=(x||[]).filter(function(m){return m.type===type})},function(){}));
  return job.p=Promise.all(w).then(function(){delete pending[type];
    function pages(n){var seen={},out=[];for(var p=0;p<4;p++)(got[n+p]||[]).forEach(function(m){if(m.id&&!seen[m.id]){seen[m.id]=1;out.push(m)}});return out}
    var pool={},all=[];names.forEach(function(n){pages(n).forEach(function(m){if(!pool[m.id]){pool[m.id]=1;all.push(m)}})});
    var rows=[],genre=[];
    (type==='movie'?FILM:SHOW).forEach(function(g){
      genre.push([g,pages(g),1]);
      (SUBS[g]||[]).forEach(function(sub){var i=sub.indexOf('|'),t=sub.slice(0,i),rule=sub.slice(i+1);
        if(genre.some(function(x){return x[0]===t}))return;
        var found;
        if(rule[0]==='~'){var re=new RegExp(rule.slice(1)),any=/^(Christmas|Superheroes|True Stories)$/.test(t);
          found=all.filter(function(m){return(any||m.genres.indexOf(g)>=0)&&re.test(m.text)})}
        else{var two=rule.split('+');found=all.filter(function(m){return m.genres.indexOf(two[0])>=0&&m.genres.indexOf(two[1])>=0})}
        genre.push([t,found,6])})});
    brit.forEach(function(b){genre.push([b[0],b[1],1])});
    genre.sort(function(a,b){return a[0].localeCompare(b[0])});
    /* major new releases: out in the last 12 months, most popular first */
    var now=Date.now(),recent=all.filter(function(m){var t=Date.parse(m.released);return t<=now&&t>now-365*864e5&&m.popularity>=0.5})
      .sort(function(a,b){return b.popularity-a.popularity}).slice(0,60);
    /* hand-picked big launches go first, before the popularity figures catch up */
    var first={};pinned.forEach(function(m){first[m.id]=1});recent=pinned.concat(recent.filter(function(m){return!first[m.id]})).slice(0,60);
    rows=[['New Releases',recent,1],['Popular',pages('Popular'),1]].concat(genre).filter(function(x){return x[1].length>=x[2]});
    /* only replace the saved lists when nearly everything arrived */
    if(rows.length>2&&(Object.keys(got).length>total*0.8||!cache[type])){
      cache[type]=rows.map(function(x){return[x[0],x[1].slice(0,100).map(function(m){return{id:m.id,name:m.name,poster:m.poster}})]});
      if(Object.keys(got).length>total*0.8)keep('rows-'+type,{at:Date.now(),rows:cache[type]})}
    return rows})}
function genres(type){navBar();var id=screenId,msg=el('div','center','Loading…');
  function fill(rows){if(id!==screenId)return;msg.remove();
    rows.forEach(function(x){cardRow(x[0],x[1],function(m){
      var mine=items.filter(function(i){return i._id===m.id})[0];
      choose(mine||{_id:m.id,type:type,name:m.name,poster:m.poster},false)})});
    if(!rows.length)message('Could not load the lists. Go to another section and come back.');focus()}
  if(savedRows(type))fill(cache[type]);
  else fetchRows(type,function(p){if(id===screenId)msg.textContent='Loading lists… '+p+'%'}).then(fill)}

/* live section: whatever non-film, non-series lists the installed add-ons provide */
function base(a){return a.transportUrl.replace(/\/manifest\.json.*$/,'')}
/* the last lists are kept on the TV and shown at once; the add-ons are then asked again and the screen updated */
function live(){navBar();var id=screenId,lists=[],saved=(stored('live')||{}).lists||{},nav_=view.lastChild,titles=[''],msg=null,shown='';
  addons.forEach(function(a){((a.manifest&&a.manifest.catalogs)||[]).forEach(function(k){
    var needs=(k.extra||[]).some(function(x){return x.isRequired})||(k.extraRequired||[]).length;
    if(k.type!=='movie'&&k.type!=='series'&&k.type!=='other'&&!needs){var key_=base(a)+'/'+k.type+'/'+k.id;lists.push({a:a,k:k,key:key_,metas:saved[key_]})}})});
  if(!lists.length){message('None of your add-ons has a live or sports list.');return}
  var left=lists.length;
  function draw(){var have=lists.filter(function(x){return x.metas&&x.metas.length}),now_=JSON.stringify(have.map(function(x){return[x.key,x.metas]}))+(left?'':'.');
    if(now_===shown)return;shown=now_;
    var was=titles[r],col=c,row=r;
    while(view.lastChild!==nav_)view.removeChild(view.lastChild);grid.length=1;titles=[''];
    have.forEach(function(x){var name=x.k.name||x.a.manifest.name||x.k.id,n=grid.length;cardRow(name,x.metas,function(m){
      open_(function(){links(m.type||x.k.type,m.id,m.name,0,null)})});if(grid.length>n)titles[n]=name});
    if(!have.length)message(left?'Loading…':'Nothing is listed right now.');
    if(row>0){var at=titles.indexOf(was);r=at>0?at:Math.min(row,grid.length-1);c=col;if(grid[r])grid[r].pos=col}
    focus()}
  draw();
  lists.forEach(function(l){json(base(l.a)+'/catalog/'+l.k.type+'/'+encodeURIComponent(l.k.id)+'.json',{},20000)
    .then(function(j){l.metas=(j.metas||[]).slice(0,100).map(function(m){return{id:m.id,type:m.type,name:m.name,poster:m.poster,background:m.background}})},function(){}).then(function(){
      left--;
      if(!left){var out={};lists.forEach(function(x){if(x.metas)out[x.key]=x.metas});keep('live',{lists:out})}
      if(id===screenId&&!playing)draw()})})}

/* own lists, kept on this TV */
function loadLists(){try{return JSON.parse(localStorage.getItem(pk('lists')))||[]}catch(e){return[]}}
function saveLists(l){try{localStorage.setItem(pk('lists'),JSON.stringify(l))}catch(e){say('Could not save your list')}}
function listed(l,item){return l.items.some(function(i){return i._id===item._id})}
function copyOf(i){return{_id:i._id,type:i.type,name:i.name,poster:i.poster}}
function picker(item){el('h1','',esc('Add '+item.name+' to a list'));
  loadLists().forEach(function(l,n){line((listed(l,item)?'✓  ':'     ')+l.name,function(){
    var all=loadLists(),x=all[n];
    if(listed(x,item))x.items=x.items.filter(function(i){return i._id!==item._id});else x.items.unshift(copyOf(item));
    saveLists(all);var at=r;show(function(){picker(item)});r=at;focus()})});
  line('+  New list',function(){open_(function(){newList(item)})});
  el('p','hint','OK ticks or unticks a list. Press Back when you are done.')}
function newList(item){el('h1','','Name your new list');
  var input=el('input','name','');input.maxLength=40;input.placeholder='For example: Christmas Films';
  el('p','hint','Press Done on the keyboard to save, or Back to cancel.');
  typing={input:input,done:function(){var name=input.value.trim();if(!name){back();return}
    var all=loadLists(),x=all.filter(function(l){return l.name.toLowerCase()===name.toLowerCase()})[0];
    if(!x){x={name:name,items:[]};all.push(x)}
    if(!listed(x,item))x.items.unshift(copyOf(item));saveLists(all);say('Added to '+x.name);back()}};
  setTimeout(function(){input.focus()},100)}
function manageLists(){el('h1','','Your lists');
  loadLists().forEach(function(l,n){line('Delete “'+l.name+'” ('+l.items.length+')',function(){open_(function(){
    el('h1','',esc('Delete “'+l.name+'”?'));line('No, keep it',back);
    line('Yes, delete this list',function(){var all=loadLists();all.splice(n,1);saveLists(all);stack.pop();back()})})})});
  if(!grid.length){message('You have no lists. Open a film or show and choose Add to list.')}}

/* search every film and TV show */
var query='';
function searchBox(){el('h1','','Search films and TV shows');
  var input=el('input','name','');input.maxLength=60;input.value=query;input.placeholder='Type a title';
  el('p','hint','Press Done on the keyboard to search, or Back to cancel.');
  typing={input:input,done:function(){query=input.value.trim();back()}};
  setTimeout(function(){input.focus()},100)}
function searchPage(){navBar();line(query?'Search: '+query+'  (OK to change)':'Type a title to search',function(){open_(searchBox)});
  if(!query)return;var q=query,id=screenId,key='find'+q.toLowerCase();
  function results(x){var rows=0;[['Films',x[0]],['TV Shows',x[1]]].forEach(function(t){if(t[1].length)rows++;cardRow(t[0],t[1],function(i){choose(mine(i))})});
    if(!rows)message('Nothing found for “'+q+'”.')}
  if(cache[key]){results(cache[key]);return}
  var wait=el('p','hint','Searching…');
  Promise.all(['movie','series'].map(function(type){
    return json('https://v3-cinemeta.strem.io/catalog/'+type+'/top/search='+encodeURIComponent(q)+'.json',{},15000)
      .then(function(j){return(j.metas||[]).map(function(m){return{_id:m.id,type:type,name:m.name,poster:m.poster}})},function(){return null})}))
    .then(function(x){var failed=!x[0]||!x[1];x=[x[0]||[],x[1]||[]];if(!failed)cache[key]=x;if(id!==screenId)return;wait.remove();
      if(failed&&!x[0].length&&!x[1].length){message('Search didn’t work. Check the internet connection and try again.');return}
      var before=grid.length;results(x);if(grid.length>before){r=before;c=0;focus()}})}
function choose(item){open_(function(){detail(item)})}
function getMeta(type,id){var k='meta'+id;if(cache[k])return Promise.resolve(cache[k]);
  return json(CINE+type+'/'+encodeURIComponent(id)+'.json').then(function(j){if(!j.meta)throw new Error('No details for this title');return cache[k]=j.meta})}
function detail(item){var id=screenId,top=stack[stack.length-1],pos=top.pos;top.async=true;
  view.onfocusmove=function(){top.pos={r:r,c:c,season:r===1?c:(top.pos&&top.pos.season||0)}};el('h1','',esc(item.name));message('Loading…');
  getMeta(item.type,item._id).then(function(m){if(id!==screenId)return;view.innerHTML='';grid=[];r=0;c=0;
    (item.type==='series'?showPage:filmPage)(item,m);if(pos&&grid[pos.r]){if(item.type==='series'&&pos.r===2){r=1;c=pos.season;focus()}r=pos.r;c=pos.c}focus()})
  .catch(function(){if(id!==screenId)return;open__links(item)})}
/* if there are no details, fall back to the links page in place */
function open__links(item){stack.pop();open_(function(){links(item.type,item._id,item.name,0,item)})}
function list(v){return [].concat(v||[]).slice(0,5).join(', ')}
function trailerId(m){var a=m.trailerStreams&&m.trailerStreams[0], b=m.trailers&&m.trailers[0];var v=(a&&a.ytId)||(b&&b.source)||'';return/^[\w-]{6,20}$/.test(v)?v:''}
function hero(m,small){var h=el('div','hero'+(small?' small':''),'');
  if(m.background)h.style.backgroundImage='linear-gradient(90deg,rgba(14,14,13,.97) 35%,rgba(14,14,13,.35)),url("'+String(m.background).replace(/["\\\n]/g,'')+'")';
  var facts=[m.releaseInfo||m.year,m.runtime,m.imdbRating?'★ '+m.imdbRating:'',list(m.genres||m.genre)].filter(Boolean).join('   •   ');
  el('h1','',esc(m.name),h);el('p','facts',esc(facts),h);el('p','plot',esc(m.description||''),h);
  if(!small){if(m.cast&&m.cast.length)el('p','who','Starring '+esc(list(m.cast)),h);if(m.director&&m.director.length)el('p','who','Director: '+esc(list(m.director)),h)}
  return el('div','bar','',h)}
function actions(bar,item,m,watch){var cells=[];
  function button(t,go){var cell={el:el('div','btn',esc(t),bar),go:go};cells.push(cell);return cell}
  if(watch)button(item.state&&item.state.timeOffset>0?'▶ Resume':'▶ Watch',watch);
  var t=trailerId(m);if(t)button('Trailer',function(){trailer(t)});
  var lib=button(inLibrary(item)?'Remove from library':'Add to library',function(){var on=!inLibrary(item);
    save(item,function(i){i.removed=!on;i.temp=false}).then(function(){say(on?'Added to library':'Removed from library');lib.el.textContent=on?'Remove from library':'Add to library'},function(){say('Could not update your library')})});
  button('Add to list',function(){open_(function(){picker(item)})});
  grid.push(cells)}
function mine(item){return items.filter(function(i){return i._id===item._id})[0]||item}
function filmPage(item,m){item=mine(item);var bar=hero(m);
  bar.parentNode.classList.add('film');actions(bar,item,m,function(){open_(function(){var i=mine(item);links(i.type,i._id,i.name,i.state&&i.state.timeOffset||0,i)})});
  suggest(item,m)}
/* films that share genres, director or cast */
function similar(m,id,type){type=type||'movie';if(cache['like'+id])return Promise.resolve(cache['like'+id]);
  var genres=[].concat(m.genres||m.genre||[]).slice(0,3);if(!genres.length)return Promise.resolve([]);
  var urls=[];genres.forEach(function(g){[0,50].forEach(function(skip){urls.push(CATS+type+'/top/genre='+encodeURIComponent(g)+(skip?'&skip='+skip:'')+'.json')})});
  function shared(a,b){return [].concat(a||[]).filter(function(v){return [].concat(b||[]).indexOf(v)>=0}).length}
  var year=parseInt(m.releaseInfo||m.year,10)||0;
  return Promise.all(urls.map(function(u){return cache[u]||(cache[u]=json(u,{},15000).then(function(x){return x.metas||[]},function(){delete cache[u];return[]}))})).then(function(all){
    var seen={},out=[];seen[id]=1;
    [].concat.apply([],all).forEach(function(x){if(!x.id||seen[x.id]||!x.poster)return;seen[x.id]=1;
      var y=parseInt(x.releaseInfo||x.year,10)||0;
      var score=shared(genres,x.genres||x.genre)*3+shared(m.director,x.director)*6+shared(m.cast,x.cast)*3+(y&&year?Math.max(0,3-Math.abs(y-year)/5):0)+(parseFloat(x.imdbRating)||0)/5;
      out.push({score:score,_id:x.id,type:type,name:x.name,poster:x.poster,text:x.description||'',year:x.releaseInfo||x.year||''})});
    out.sort(function(a,b){return b.score-a.score});out=out.slice(0,20);
    if(out.length)cache['like'+id]=out;return out})}
function suggest(item,m){var screen=screenId;
  function add(list){if(screen!==screenId)return;cardRow('More like this',list,function(i){choose(mine(i))})}
  if(cache['like'+item._id])add(cache['like'+item._id]);else similar(m,item._id).then(add)}
/* Home: suggestions built from your lists and library */
function seeds(){var seen={},out=[];
  function add(i){if(!seen[i._id]&&/^tt/.test(i._id)&&(i.type==='movie'||i.type==='series')){seen[i._id]=1;out.push(i)}}
  loadLists().forEach(function(l){l.items.slice(0,4).forEach(add)});
  items.filter(function(i){return!i.removed&&!i.temp}).sort(function(a,b){return when(b)-when(a)}).forEach(add);
  return out.slice(0,10)}
function recommend(from){var have={};items.forEach(function(i){have[i._id]=1});loadLists().forEach(function(l){l.items.forEach(function(i){have[i._id]=1})});
  return Promise.all(from.map(function(seed){return getMeta(seed.type,seed._id).then(function(m){return similar(m,seed._id,seed.type)})
      .then(function(list){return{seed:seed,list:list}},function(){return{seed:seed,list:[]}})}))
    .then(function(all){var found={};
      all.forEach(function(x){x.list.forEach(function(p,n){if(have[p._id])return;
        var f=found[p._id]||(found[p._id]={p:p,score:0,why:x.seed.name});f.score+=30-n})});
      var ranked=Object.keys(found).map(function(k){return found[k]}).sort(function(a,b){return b.score-a.score});
      /* no more than three for any one title, so the strip stays varied */
      var per={},out=[];ranked.forEach(function(f){per[f.why]=(per[f.why]||0)+1;if(per[f.why]<=3&&out.length<15)out.push(f)});
      return out})}
var touched=false;
function featured(){var from=seeds();if(!from.length)return;
  var key='recs'+from.map(function(i){return i._id}).join(),screen=screenId,head=el('h2','','Recommended for you'),box=el('div','row featured','');
  function draw(list,late){if(!list.length){head.remove();box.remove();return}
    var cells=list.map(function(f){var p=f.p,card=el('div','card big','<div class="shade"><h3>'+esc(p.name)+'</h3><small>'+esc([p.year,'Because you have '+f.why].filter(Boolean).join('  •  '))+'</small><p>'+esc(p.text)+'</p></div>',box);card._film=p;
      card.style.backgroundImage='url("https://images.metahub.space/background/medium/'+encodeURIComponent(p._id)+'/img"),url("'+String(p.poster).replace(/["\\\n]/g,'')+'")';
      return{el:card,go:function(){choose(mine(p))}}});
    grid.splice(1,0,cells);
    if(late){if(!touched){r=1;c=0}else if(r>=1)r++;focus()}}
  if(cache[key])draw(cache[key]);
  else{head.textContent='Finding recommendations…';recommend(from).then(function(list){if(list.length)cache[key]=list;if(screen!==screenId)return;head.textContent='Recommended for you';draw(list,true)})}}
function showPage(item,m){item=mine(item);var bar=hero(m,true);actions(bar,item,m);
  var vids=(m.videos||[]).filter(function(v){return v.id});
  var nums=vids.map(function(v){return v.season||0}).filter(function(v,i,a){return a.indexOf(v)===i}).sort(function(a,b){return(a||999)-(b||999)});
  if(!nums.length){message('No episodes found.');return}
  function name(n){return n?'Season '+n:'Specials'}
  function inSeason(n){return vids.filter(function(v){return(v.season||0)===n}).sort(function(a,b){return a.episode-b.episode})}
  function img(src){return src?'<img loading="lazy" src="'+esc(src)+'">':'<div class="ph"></div>'}
  var sbox=el('div','row seasons',''),title=el('h2','',''),ebox=el('div','row eps',''),shown=null,sc=[],ec=[];
  function episodes(n){if(shown===n)return;shown=n;ebox.innerHTML='';ebox.scrollLeft=0;ec.length=0;ec.pos=0;title.textContent=name(n);
    sc.forEach(function(x){x.el.classList.toggle('on',x.n===n)});
    inSeason(n).forEach(function(v){var st=mine(item).state||{};
      var card=el('div','ep',img(v.thumbnail)+(st.video_id===v.id?progress(st):'')+'<h3>'+esc(v.episode+'. '+(v.name||v.title||''))+'</h3><p>'+esc(v.overview||v.description||'No description.')+'</p>',ebox);
      ec.push({el:card,id:v.id,go:function(){open_(function(){var s=mine(item).state||{};
        links('series',v.id,item.name+' '+(v.season||0)+'x'+v.episode,s.video_id===v.id?s.timeOffset:0,mine(item))})}})})}
  nums.forEach(function(n){var all=inSeason(n),first=all[0]||{},year=String(first.released||first.firstAired||'').slice(0,4);
    var card=el('div','season',img(first.thumbnail||m.poster)+'<p>'+name(n)+'</p><small>'+all.length+' episodes'+(year?' • '+year:'')+'</small>',sbox);
    sc.push({el:card,n:n,on:function(){episodes(n)},go:function(){r=2;c=0;focus()}})});
  grid.push(sc);grid.push(ec);
  var last=(item.state&&item.state.video_id)||'',at=vids.filter(function(v){return v.id===last})[0];
  var start=at?at.season||0:nums[0];episodes(start);sc.pos=nums.indexOf(start);
  r=1;c=nums.indexOf(start);
  if(at){var k=ec.map(function(x){return x.id}).indexOf(last);if(k>=0){ec.pos=k;focus();r=2;c=k}}}

/* trailers play through a small hosted page, so YouTube accepts them */
var trailerBox=null;
function trailer(yt){say('Loading trailer…');
  fetch(PAGES+'trailer.html',{cache:'no-store'}).then(function(x){if(!x.ok)throw 0;say('');
    trailerBox=document.createElement('iframe');trailerBox.id='trailer';trailerBox.setAttribute('allow','autoplay; encrypted-media');
    trailerBox.tabIndex=-1;trailerBox.src=PAGES+'trailer.html?v='+yt;document.body.appendChild(trailerBox);window.focus()})
  .catch(function(){say('Trailers need GitHub Pages switched on')})}
function closeTrailer(){trailerBox.remove();trailerBox=null;window.focus()}

function hasStream(a,type,vid){var m=a.manifest||{};return (m.resources||[]).some(function(x){
  var o=typeof x==='string'?{name:x}:x, types=o.types||m.types||[], pre=o.idPrefixes||m.idPrefixes;
  return o.name==='stream'&&types.indexOf(type)>=0&&(!pre||pre.some(function(p){return vid.indexOf(p)===0}))})}
function textOf(s){return [s.name,s.title,s.description,s.behaviorHints&&s.behaviorHints.filename].filter(Boolean).join(' ')}
function quality(t){return /2160p|\b4k\b|\buhd\b/i.test(t)?4:/1080p|720p|\bhd\b/i.test(t)?3:/480p|\bsd\b/i.test(t)?2:1}
function sizeGB(s,t){if(s.behaviorHints&&s.behaviorHints.videoSize)return s.behaviorHints.videoSize/1073741824;
  var m=t.match(/([\d.]+)\s?(GB|MB)\b/i);return m?(m[2].toUpperCase()==='GB'?+m[1]:m[1]/1024):0}
function usable(s){var t=textOf(s),g=sizeGB(s,t);
  if(!/^https?:/i.test(s.url||''))return false;
  if(/hindi|tamil|telugu|\bfake\b/i.test(t))return false;
  return !(g&&g<0.3&&quality(t)>=3)}

function fresh(item){return api('datastoreGet',{collection:'libraryItem',ids:[item._id],all:false}).then(function(res){
  if(res&&res[0])return res[0];var now=new Date().toISOString();
  return{_id:item._id,name:item.name,type:item.type,poster:item.poster||null,posterShape:'poster',removed:true,temp:true,_ctime:now,_mtime:now,
    state:{lastWatched:null,timeWatched:0,timeOffset:0,overallTimeWatched:0,timesWatched:0,flaggedWatched:0,duration:0,video_id:null,watched:null,noNotif:false},behaviorHints:{}}})}
function save(item,change){return fresh(item).then(function(i){change(i);i._mtime=new Date().toISOString();
  return api('datastorePut',{collection:'libraryItem',changes:[i]}).then(function(){
    var n=items.findIndex(function(x){return x._id===i._id});if(n<0)items.push(i);else items[n]=i;return i})})}
function inLibrary(item){return items.some(function(i){return i._id===item._id&&!i.removed&&!i.temp})}

var SORTS=['Quality','File size','Default'], BANDS=[['All sizes',0,1e9],['50 GB+',50,1e9],['20-50 GB',20,50],['10-20 GB',10,20],['Under 10 GB',0,10]];
var TAGS=[['Remux',/remux/i],['BluRay',/blu-?ray|bdrip|brrip/i],['WEB',/web-?(dl|rip)|\bweb\b/i],['HDTV',/hdtv/i],['Camera copy',/\b(cam|camrip|hdcam|telesync|hdts)\b/i],
  ['Dolby Vision',/dolby.?vision|\bdv\b|dovi/i],['HDR',/\bhdr(10)?\+?\b/i],['Atmos',/atmos/i],['DTS',/\bdts/i],['5.1',/(^|[^\d])5\.1(?!\s?[gm]b)/i],['HEVC',/hevc|[xh]\.?265/i],['3D',/\b3d\b|\bsbs\b/i]];
function plain(t){return String(t).replace(/[^\x20-\x7E\u00C0-\u024F]/g,' ').replace(/\s+/g,' ').trim()}
function resolution(t){return/2160p|\b4k\b|\buhd\b/i.test(t)?'4K':/1080p/i.test(t)?'1080p':/720p/i.test(t)?'720p':/480p|\bsd\b/i.test(t)?'SD':quality(t)===3?'HD':'–'}
/* the add-on's own wording, without emojis, dots between words or repeated text */
function details(s){var h=s.behaviorHints||{},seen={},out=[];
  [s.title,s.description,h.filename].filter(Boolean).join('\n').split('\n').forEach(function(part){
    var t=plain(part.replace(/\ud83d\udc64\s*/g,'Seeders ').replace(/\ud83d\udcbe\s*[\d.]+\s?[GM]B/gi,' ').replace(/\u2699\ufe0f?\s*/g,'Source: ')).replace(/\.(mkv|mp4|avi|ts)$/i,'').replace(/[._]+(?=[A-Za-z])|(?<=[A-Za-z])[._]+/g,' ').replace(/\s+/g,' ').trim(), k=t.toLowerCase().replace(/[^a-z0-9]/g,'');
    if(k&&!seen[k]){seen[k]=1;out.push(t)}});
  return out.join('  |  ')}
/* HDR and Dolby Vision copies play very dim in the glasses app, so it leaves them out unless HDR is switched on */
var HDR=/dolby.?vision|dovi|(^|[^a-z])(dv|hlg|hdr(10)?(\+|plus)?)(?![a-z])/i;
function hdrOff(){return !!window.Native&&stored('hdr')!==true}
function usable(list){return hdrOff()?list.filter(function(s){return !HDR.test(textOf(s))}):list}
function row(s,box){var t=textOf(s),g=sizeGB(s,t),tags=TAGS.filter(function(x){return x[1].test(t)}).map(function(x){return x[0]});
  var label=tags.join('  •  ')||plain(s.name||s.title||'Link').slice(0,50)||'Link';
  return el('div','line link','<span class="res">'+resolution(t)+'</span><span class="size">'+(g?(g<1?Math.round(g*1024)+' MB':g.toFixed(1)+' GB'):'–')+'</span><span class="what"><b>'+esc(label)+'</b><small>'+esc(details(s))+'</small></span><span class="from">'+esc(plain(s.from||'').slice(0,24))+'</span>',box)}
/* Continue Watching goes straight back to the link used last time. If it has gone, or won't play, you're left on the list */
function resumeLast(item){var p=(stored(pk('pick'))||{})[item._id],vid=item.state&&item.state.video_id||(item.type==='movie'?item._id:'');
  if(!vid)return choose(item);
  var ep=String(vid).split(':'),again={pick:p&&p.vid===vid?p:null};
  open_(function(){links(item.type,vid,item.name+(ep.length>2?' '+ep[1]+'x'+ep[2]:''),0,item,null,again)})}
function links(type,vid,title,resume,item,preset,again){var id=screenId,found=preset||[],asked=preset?[]:addons.filter(function(a){return hasStream(a,type,vid)}),left=asked.length,failed=0,pid=item?item._id:String(vid).split(':')[0];
  touched=false;
  el('h1','',esc(title));var bar=el('div','bar',''),box=el('div','','');
  if(item)resume=(function(){var i=items.filter(function(x){return x._id===item._id})[0];
    return i&&i.state&&(i.state.video_id===vid||type==='movie')?i.state.timeOffset:resume})();
  function draw(){if(id!==screenId||playing)return;var cur=grid[r]&&grid[r][c]&&grid[r][c].s, onBar=r===0, col=c;
    bar.innerHTML='';box.innerHTML='';grid=[];
    var cells=[];function button(text,go){cells.push({el:el('div','btn',esc(text),bar),go:go})}
    button('Sort: '+SORTS[sortMode],function(){sortMode=(sortMode+1)%SORTS.length;draw()});
    button(BANDS[sizeBand][0],function(){sizeBand=(sizeBand+1)%BANDS.length;draw()});
    if(item)button(inLibrary(item)?'Remove from library':'Add to library',function(){var on=!inLibrary(item);
      save(item,function(i){i.removed=!on;i.temp=false}).then(function(){say(on?'Added to library':'Removed from library');draw()},function(){say('Could not update your library')})});
    if(window.Native)button('HDR links: '+(hdrOff()?'Off':'On'),function(){keep('hdr',hdrOff());draw()});
    grid.push(cells);
    var list=usable(found).filter(function(s){var g=sizeGB(s,textOf(s));return !sizeBand||(g>=BANDS[sizeBand][1]&&g<BANDS[sizeBand][2])});
    function size(s){return sizeGB(s,textOf(s))}
    if(sortMode<2)list.sort(function(a,b){return (sortMode===0?quality(textOf(b))-quality(textOf(a)):0)||size(b)-size(a)});
    var at=0;
    list.forEach(function(s){var e=row(s,box);
      grid.push([{el:e,s:s,go:function(){autoCount=0;remember(pid,s,vid);if(again)again.pick=null;play(s.url,resume,item,vid)}}]);if(s===cur)at=grid.length-1});
    if(!list.length)el('div','center',left?'Finding links…':(found.length?(usable(found).length?'Nothing in that size. Change the filter.':'Only HDR copies found. Turn HDR links on to see them.'):failed?'No playable links ('+failed+' add-on(s) did not answer).':'No playable links. Torrents need a debrid add-on.'),box);
    if(onBar&&cur===undefined&&grid.length>1&&!touched){r=1;c=0}else if(onBar){r=0;c=col}else{r=at||1;c=0}
    var want=!touched&&bestLink(list,pid);
    if(want){r=list.indexOf(want)+1;c=0;grid[r][0].el.querySelector('.what b').insertAdjacentHTML('afterbegin','<i class="like">Like last time</i> ')}
    focus();
    var p=again&&again.pick;if(!p)return;
    if(touched){again.pick=null;return}
    var all=usable(found),hit=all.filter(function(s){return s.url===p.url})[0]||(!left&&all.filter(function(s){return textOf(s)===p.text&&(s.from||'')===p.from})[0]);
    if(hit){again.pick=null;autoCount=0;remember(pid,hit,vid);play(hit.url,resume,item,vid)}
    else if(!left){again.pick=null;say('Your last link isn’t there now. Pick another.')}
    else say('Looking for your last link…')}
  draw();
  asked.forEach(function(a){json(base(a)+'/stream/'+type+'/'+encodeURIComponent(vid)+'.json',{},25000)
    .then(function(j){found=found.concat(usable(j.streams||[]).map(function(s){s.from=a.manifest&&a.manifest.name;return s}))},function(){failed++}).then(function(){left--;draw()})})}

function say(t,keep){osd.textContent=t;osd.style.display=t?'block':'none';clearTimeout(timer);if(t&&!keep)timer=setTimeout(function(){say('')},3000)}
var subBox=document.getElementById('subs'), menu=document.getElementById('menu');
var bar=el('div','','',document.body), barTimer, iconSel=-1, seek=null;bar.id='bar';
var barInfo=el('div','','',bar), barIcons=el('div','icons','',bar);
var ICONS=[['sub','Subtitles','<path d="M3 5h18v14H3z"/><path d="M10.5 10.5a2 2 0 1 0 0 3M17 10.5a2 2 0 1 0 0 3"/>'],
  ['audio','Audio','<path d="M4 9h4l5-4v14l-5-4H4z"/><path d="M16.5 9a4 4 0 0 1 0 6M19 6.5a8 8 0 0 1 0 11"/>']];
function drawIcons(){barIcons.innerHTML=ICONS.map(function(x,n){return'<div class="ic'+(n===iconSel?' focus':'')+'"><svg viewBox="0 0 24 24">'+x[2]+'</svg><small>'+x[1]+'</small></div>'}).join('')}
function clock(ms){var t=Math.floor(ms/1000),h=Math.floor(t/3600),m=Math.floor(t/60)%60,s=t%60;return(h?h+':'+(m<10?'0':''):'')+m+':'+(s<10?'0':'')+s}
function drawBar(ms){var at=ms,len=0;try{len=webapis.avplay.getDuration();if(at===undefined)at=webapis.avplay.getCurrentTime()}catch(e){return}
  var ep=String(now.vid||'').split(':'),title=((now.item&&now.item.name)||'')+(ep.length>2?'  •  Series '+ep[1]+', episode '+ep[2]:'');
  var left=Math.max(0,len-at),mins=Math.ceil(left/60000),ends=new Date(Date.now()+left);
  barInfo.innerHTML='<b>'+esc(title)+'</b>'+(len>0?'<div class="track"><i style="width:'+Math.min(100,at/len*100)+'%"></i></div><span>'+clock(at)+' of '+clock(len)+pictureSize()+'</span><em>'+
    (mins>=60?Math.floor(mins/60)+'h '+(mins%60)+'m':mins+' min')+' left  •  ends '+ends.getHours()+':'+(ends.getMinutes()<10?'0':'')+ends.getMinutes()+'</em>':'<span>Live</span>')}
function showBar(keep){if(!now||!now.ready)return;drawBar(seek?seek.to:undefined);drawIcons();bar.style.display='block';document.body.classList.add('barred');clearTimeout(barTimer);if(!keep)barTimer=setTimeout(hideBar,iconSel<0?5000:9000)}
/* skipping: pause, move along the bar, and show the real picture at that spot */
function scrub(dir){if(!now||!now.ready)return;var av=webapis.avplay,len=av.getDuration();if(!(len>0))return;
  if(!seek){var was=av.getState()==='PLAYING';if(was)av.pause();seek={to:av.getCurrentTime(),resume:was,n:0,dir:dir,busy:false}}
  clearTimeout(seek.timer);seek.n=dir===seek.dir?seek.n+1:1;seek.dir=dir;
  var step=seek.n>10?120000:seek.n>5?60000:dir<0?10000:30000;
  seek.to=Math.max(0,Math.min(len-3000,seek.to+dir*step));say('');iconSel=-1;showBar(true);seek.timer=setTimeout(jump,450)}
function jump(){var s=seek;if(!s||s.busy)return;var sent=s.to;s.busy=true;
  function done(){s.busy=false;if(seek!==s)return;clearTimeout(s.timer);
    if(s.to!==sent){jump();return}
    if(s.now)finish();else if(s.resume)s.timer=setTimeout(finish,2000);else{seek=null;showBar(true)}}
  try{webapis.avplay.seekTo(sent,done,done)}catch(e){done()}}
function finish(){var s=seek;if(!s)return;clearTimeout(s.timer);seek=null;if(s.resume)webapis.avplay.play();showBar()}
/* OK while skipping: play from the chosen spot straight away */
function playFromHere(){var s=seek;clearTimeout(s.timer);s.resume=true;s.now=true;if(!s.busy)jump()}
function hideBar(){iconSel=-1;clearTimeout(barTimer);bar.style.display='none';document.body.classList.remove('barred')}
var now=null, cues=[], embedded=false, menuItems=null, mi=0, subTimer, subChoice='Off', audioChoice=null;
function saveProgress(){var p=now;if(!p||!p.item||!p.ready)return;
  var at=0,len=0;try{at=webapis.avplay.getCurrentTime();len=webapis.avplay.getDuration()}catch(e){return}
  if(!(at>60000&&len>0))return;
  save(p.item,function(i){var s=i.state=i.state||{};s.lastWatched=new Date().toISOString();s.duration=len;s.video_id=p.vid;
    var end=at>len*0.92;if(end&&!p.counted){s.timesWatched=(s.timesWatched||0)+1;p.counted=true}s.timeOffset=end?0:at}).catch(function(){})}
function stop(){if(!playing)return;saveProgress();clearInterval(subTimer);now=null;
  try{webapis.avplay.stop();webapis.avplay.close()}catch(e){}screensaver(true);
  closeMenu();if(seek){clearTimeout(seek.timer);seek=null}hideBar();subBox.textContent='';playing=false;document.body.classList.remove('playing');player.style.display='none';say('');focus()}
function screensaver(on){try{webapis.appcommon.setScreenSaver(webapis.appcommon.AppCommonScreenSaverState[on?'SCREEN_SAVER_ON':'SCREEN_SAVER_OFF'])}catch(e){}}
function fail(t){stop();say(t)}
function play(url,resume,item,vid){
  try{var av=webapis.avplay;playing=true;now={item:item,vid:vid,ready:false,subs:[]};cues=[];embedded=false;subChoice='Off';audioChoice=null;
    document.body.classList.add('playing');player.style.display='block';say('Loading…',true);screensaver(false);
    av.open(url);keepShape();
    av.setListener({onbufferingstart:function(){say('Buffering…',true)},onbufferingcomplete:function(){say('')},
      oncurrentplaytime:function(ms){if(now&&bar.style.display==='block')drawBar(seek?seek.to:ms);if(embedded||!cues.length)return;var q=cues.filter(function(x){return ms>=x.a&&ms<=x.b});
        subBox.textContent=q.map(function(x){return x.t}).join('\n')},
      onsubtitlechange:function(d,text){if(!embedded)return;subBox.textContent=String(text).replace(/<br\s*\/?>/gi,'\n').replace(/<[^>]+>/g,'');
        var was=subBox.textContent;setTimeout(function(){if(subBox.textContent===was)subBox.textContent=''},+d||4000)},
      onstreamcompleted:function(){var done=now,len=0;try{len=av.getDuration()}catch(e){}stop();if(done&&done.item&&done.item.type==='series'&&len>300000)nextUp(done)},onerror:function(e){fail('That link would not play. Try another.')}});
    av.prepareAsync(function(){if(!playing)return;keepShape();var go=function(){av.play();keepShape();setTimeout(function(){if(playing)keepShape()},1500);now.ready=true;say('');showBar();english(now)};
      if(resume>0&&resume<av.getDuration())av.seekTo(resume,go,go);else go()},
      function(){fail('That link would not open. Try another.')});
    subTimer=setInterval(saveProgress,60000);
    if(vid)findSubs(now,vid);
  }catch(e){fail('Could not start the player: '+e.message)}}
/* never stretch the picture: black bars instead */
/* the screen position is set again after the shape, as some TVs move the picture when the shape changes */
/* Inside an old set, work out the picture's own shape and centre it ourselves, so the bars above
   and below a widescreen film are always the same size. */
var shapeText='';
function videoSize(){try{var v=webapis.avplay.getCurrentStreamInfo().filter(function(s){return s.type==='VIDEO'})[0],i=JSON.parse(v.extra_info);
  return +i.Width&&+i.Height?{w:+i.Width,h:+i.Height}:null}catch(e){return null}}
function keepShape(){var av=webapis.avplay,tv=TVS[look()],s=videoSize(),o=player,r=tv?{x:tv.x,y:tv.y,w:tv.w,h:tv.h}:{x:0,y:0,w:1920,h:1080},fit=tv&&s;
  if(fit){var k=Math.min(tv.w/s.w,tv.h/s.h),w=Math.round(s.w*k/2)*2,h=Math.round(s.h*k/2)*2;r={x:tv.x+Math.round((tv.w-w)/2),y:tv.y+Math.round((tv.h-h)/2),w:w,h:h}}
  try{av.setDisplayMethod(fit?'PLAYER_DISPLAY_MODE_FULL_SCREEN':'PLAYER_DISPLAY_MODE_LETTER_BOX')}catch(e){}
  try{av.setDisplayRect(r.x,r.y,r.w,r.h)}catch(e){}
  if(o){o.style.left=tv?r.x+'px':'';o.style.top=tv?r.y+'px':'';o.style.width=tv?r.w+'px':'';o.style.height=tv?r.h+'px':''}
  shapeText=s?'  •  '+s.w+'×'+s.h:''}
function pictureSize(){return shapeText}
/* start on the English soundtrack when the file has more than one. The TV only takes the change once it is really
   playing, and sometimes ignores the first try, so check and try again for the first few seconds */
function english(p){var goes=0,done=false;
  function look_(){if(now!==p||audioChoice||done&&goes>5)return;goes++;
    var again=function(){if(goes<12)setTimeout(look_,goes<4?900:2500)};
    try{var av=webapis.avplay;if(av.getState()!=='PLAYING')return again();
      var audio=av.getTotalTrackInfo().filter(function(t){return t.type==='AUDIO'});if(!audio.length)return again();
      if(audio.length<2){var o={};try{o=JSON.parse(audio[0].extra_info)}catch(e){}var l=o.language||o.track_lang||'';
        if(l&&!/^\s*(en|eng|english|und|mul|zxx)([^a-z]|$)/i.test(l)){say('This link has no English audio. Go back and try another link');setTimeout(function(){if(now===p)say('')},7000)}return}
      var want=-1;for(var n=0;n<audio.length&&want<0;n++){var x={};try{x=JSON.parse(audio[n].extra_info)}catch(e){}
        if(/^\s*(en|eng|english)([^a-z]|$)/i.test(x.language||x.track_lang||''))want=n}
      if(want<0){if(goes>2){say('This link doesn’t label an English track. Press up, then choose Audio');setTimeout(function(){if(now===p)say('')},6000);return}return again()}
      var cur=av.getCurrentStreamInfo().filter(function(s){return s.type==='AUDIO'})[0];
      if(cur&&+cur.index===+audio[want].index&&goes>1)return;
      av.setSelectTrack('AUDIO',audio[want].index);done=true;if(goes<5)again()
    }catch(e){again()}}
  setTimeout(look_,800)}
function findSubs(p,vid){var type=vid.indexOf(':')>0?'series':'movie';
  addons.filter(function(a){return((a.manifest&&a.manifest.resources)||[]).some(function(x){return(x.name||x)==='subtitles'})}).forEach(function(a){
    json(base(a)+'/subtitles/'+type+'/'+encodeURIComponent(vid)+'.json').then(function(j){
      p.subs=p.subs.concat((j.subtitles||[]).filter(function(s){return/^(eng|en|english)$/i.test(s.lang)&&/^https?:/.test(s.url)}))},function(){})})}
function parseSubs(text){function ms(t){var p=t.replace(',','.').split(':');return Math.round(p.reduce(function(a,v){return a*60+parseFloat(v)},0)*1000)}
  return text.replace(/\r/g,'').split(/\n\n+/).map(function(block){var lines=block.split('\n'),i=lines.findIndex(function(l){return l.indexOf('-->')>=0});
    if(i<0)return null;var t=lines[i].split('-->');return{a:ms(t[0].trim()),b:ms(t[1].trim().split(' ')[0]),t:lines.slice(i+1).join('\n').replace(/<[^>]+>|\{[^}]+\}/g,'')}}).filter(Boolean)}
function subsOff(){cues=[];embedded=false;subBox.textContent=''}
function openMenu(kind){if(!now||!now.ready)return;var list=[], tracks=[];
  try{tracks=webapis.avplay.getTotalTrackInfo()}catch(e){}
  function info(t){try{var x=JSON.parse(t.extra_info);return x.language||x.track_lang||''}catch(e){return''}}
  if(kind==='audio'){var audio=tracks.filter(function(t){return t.type==='AUDIO'});
    if(!audio.length){say('This link has no audio choices');return}
    list.push({h:'Audio'});audio.forEach(function(t,n){list.push({t:'Track '+(n+1)+' '+info(t),audio:true,go:function(){
      try{webapis.avplay.setSelectTrack('AUDIO',t.index)}catch(e){say('Pause is on or the TV refused that track')}}})})}
  else{list.push({h:'Subtitles'},{t:'Off',sub:true,go:subsOff});
    tracks.filter(function(t){return t.type==='TEXT'}).forEach(function(t,n){list.push({t:'In the file '+(n+1)+' '+info(t),sub:true,go:function(){
      subsOff();embedded=true;try{webapis.avplay.setSelectTrack('TEXT',t.index)}catch(e){say('Could not use those subtitles')}}})});
    now.subs.slice(0,6).forEach(function(s,n){list.push({t:'English '+(n+1),sub:true,go:function(){subsOff();var p=now;
      fetch(s.url).then(function(x){return x.text()}).then(function(text){if(now!==p)return;cues=parseSubs(text);say(cues.length?'Subtitles on':'Those subtitles were empty')}).catch(function(){say('Could not load those subtitles')})}})})}
  hideBar();menuItems=list;mi=1;list.forEach(function(x,n){if(x.sub&&x.t===subChoice||x.audio&&x.t===audioChoice)mi=n});drawMenu()}
function drawMenu(){menu.innerHTML='';menu.style.display='block';menuItems.forEach(function(x,n){
  if(x.h){el('h2','',x.h,menu);return}
  var on=(x.sub&&x.t===subChoice)||(x.audio&&x.t===audioChoice);
  var e=el('div','line'+(n===mi?' focus':''),esc((on?'✓ ':'')+x.t),menu);if(n===mi)e.scrollIntoView({block:'nearest'})})}
function closeMenu(){menuItems=null;menu.style.display='none'}
function menuKey(k){var d=k===38?-1:k===40?1:0;
  if(d){var n=mi+d;if(menuItems[n]&&menuItems[n].h)n+=d;if(menuItems[n]&&!menuItems[n].h)mi=n;drawMenu()}
  else if(k===13){var x=menuItems[mi];if(x.sub)subChoice=x.t;else audioChoice=x.t;closeMenu();x.go()}
  else if(k===10009)closeMenu()}
/* ---- remember what kind of link you like for each film or show ---- */
function remember(id,s,vid){var all=stored(pk('pick'))||{},t=textOf(s);all[id]={res:resolution(t),gb:sizeGB(s,t),from:s.from||'',vid:vid,url:s.url,text:t};keep(pk('pick'),all)}
function bestLink(list,id){list=usable(list);var p=(stored(pk('pick'))||{})[id];if(!p||!list.length)return null;
  function score(s){var t=textOf(s),g=sizeGB(s,t);return(/\b(french|truefrench|german|italian|spanish|latino|castellano|russian|rus|polish|dubbed)\b/i.test(t)&&!/\b(eng|english|multi|dual)\b/i.test(t)?-20:0)+(resolution(t)===p.res?4:0)+((s.from||'')===p.from?2:0)+(g&&p.gb?3*Math.max(0,1-Math.abs(g-p.gb)/p.gb):0)}
  return list.slice().sort(function(a,b){return score(b)-score(a)})[0]}

/* ---- next episode starts by itself ---- */
var upNext=null, autoCount=0;
function episodesOf(m){return(m.videos||[]).filter(function(v){return v.id&&v.season>0}).sort(function(a,b){return a.season-b.season||a.episode-b.episode})}
function aired(v){return Date.parse(v.released||v.firstAired||'')||0}
function cancelNext(){if(!upNext)return;clearInterval(upNext.timer);upNext.box.remove();upNext=null;focus()}
function nextUp(done){var item=done.item;
  getMeta('series',item._id).then(function(m){var list=episodesOf(m),k=list.map(function(v){return v.id}).indexOf(done.vid),v=list[k+1];
    if(k<0||!v||playing||upNext||aired(v)>Date.now())return;
    var title=item.name+' '+v.season+'x'+v.episode,found=[],asked=addons.filter(function(a){return hasStream(a,'series',v.id)}),left=asked.length,wait=false,secs=10,ask=autoCount>=3;
    var box=el('div','','',document.body);box.id='next';
    var me=upNext={box:box,now:function(){if(left>0){wait=true;return}start_()}};
    function paint(){box.innerHTML='<small>Up next</small><b>'+esc(title)+'</b><span>'+esc(v.name||v.title||'')+'</span><em>'+
      (!left&&!found.length?'No links found for this episode. Back to close.':ask?'Still watching? Press OK to carry on, or Back to stop.':left?'Finding links…  Back to stop.':'Starts in '+secs+'  •  OK to play now, Back to stop')+'</em>'}
    function start_(){if(upNext!==me)return;var s=bestLink(found,item._id)||usable(found).slice().sort(function(a,b){return quality(textOf(b))-quality(textOf(a))})[0];
      if(!s)return;clearInterval(me.timer);box.remove();upNext=null;
      var page={fn:function(){links('series',v.id,title,0,mine(item),found)}};stack[stack.length-1]=page;show(page.fn);remember(item._id,s,v.id);play(s.url,0,mine(item),v.id)}
    function ready(){paint();if(left||!found.length)return;if(wait){start_();return}
      if(!ask)me.timer=setInterval(function(){if(--secs<=0){autoCount++;start_()}else paint()},1000)}
    paint();if(!left){ready();return}
    asked.forEach(function(a){json(base(a)+'/stream/series/'+encodeURIComponent(v.id)+'.json',{},20000)
      .then(function(j){found=found.concat(usable(j.streams||[]).map(function(s){s.from=a.manifest&&a.manifest.name;return s}))},function(){}).then(function(){left--;if(upNext===me&&!left)ready()})})
  }).catch(function(){})}

/* ---- new episodes of the shows in your library ---- */
function newEpisodes(){var s=stored(pk('neweps'));return((s&&s.list)||[]).filter(function(x){var i=items.filter(function(y){return y._id===x._id})[0];return i&&!i.removed&&!(i.state&&i.state.video_id===x.vid)})}
function checkNew(){var nk=pk('neweps'),s=stored(nk);if(s&&Date.now()-s.at<3*36e5)return;
  var shows=items.filter(function(i){return i.type==='series'&&!i.removed&&!i.temp&&/^tt/.test(i._id)}).sort(function(a,b){return when(b)-when(a)}).slice(0,40),now_=Date.now(),failed=0;
  Promise.all(shows.map(function(i){return getMeta('series',i._id).then(function(m){
      var last=String((i.state&&i.state.video_id)||'').split(':'),ls=+last[1]||0,le=+last[2]||0;
      var fresh=episodesOf(m).filter(function(v){var t=aired(v);return t&&t<=now_&&t>now_-(ls?45:21)*864e5&&(v.season>ls||v.season===ls&&v.episode>le)});
      if(!fresh.length)return null;var v=fresh[0];
      return{_id:i._id,name:i.name,type:'series',poster:i.poster,vid:v.id,date:aired(fresh[fresh.length-1]),note:'S'+v.season+' E'+v.episode+(fresh.length>1?' +'+(fresh.length-1):'')}
    }).catch(function(){failed++;return null})})).then(function(all){
    if(shows.length&&failed===shows.length)return;
    var list=all.filter(Boolean).sort(function(a,b){return b.date-a.date}),before=JSON.stringify((s&&s.list)||[]);keep(nk,{at:Date.now(),list:list});
    if(before!==JSON.stringify(list)&&!touched&&!playing&&nav==='home'&&stack.length===1)start()})}

/* ---- the Looks page ---- */
var spotWait;
function spotOf(i){var id=i._id||i.id,m=cache['meta'+id];
  if(!(m&&m.description)&&!i.text&&/^tt/.test(id)){clearTimeout(spotWait);spotWait=setTimeout(function(){getMeta(i.type,id).then(function(x){
      if(spotKey!==id)return;var p=spot.querySelector('p'),sm=spot.querySelector('small');if(p)p.textContent=x.description||'';if(sm)sm.textContent=facts_(i,x)}).catch(function(){})},350)}
  return{key:id,title:i.name,sub:facts_(i,m),text:i.text||(m&&m.description)||'',pic:i.poster||'',wide:/^tt/.test(id)?'https://images.metahub.space/background/medium/'+id+'/img':''}}
function facts_(i,m){return[i.note,(m&&(m.releaseInfo||m.year))||i.year,m&&m.imdbRating?'★ '+m.imdbRating:'',m?list(m.genres||m.genre):''].filter(Boolean).join('   •   ')}
function looksPage(){navBar();el('h1','','Choose a look');el('div','hint meta','Version 1 Jan 17:30'+(window.Native&&Native.version?' · app '+Native.version():''));
  var opts=el('div','row looks opts','');
  grid.push([['scan',scanText],['lights',lightText]].map(function(o){var b=el('div','lk opt',esc(o[1]()),opts);b.id='opt-'+o[0];return{el:b,go:function(){cycle(o[0])}}}));
  for(var i=0;i<LOOKS.length;i+=4)(function(set){var box=el('div','row looks','');
    grid.push(set.map(function(x){return{el:el('div','lk',lookTile(x),box),go:function(){setLook(x[0]);var rr=r,cc=c;show(looksPage);r=rr;c=cc;focus()}}}))})(LOOKS.slice(i,i+4))}
document.body.classList.add('app-s');

/* ---- looks: completely different designs to choose from ---- */
var LOOKS=[['classic','Classic','The one you started with','#1c1b1a','#f5f3ef','#f2b63c','sans-serif'],
  ['video','Video Shop','Tape spines; yours turns round','#10206b','#ffd400','#8a5424','Righteous'],
  ['telly','Old Telly','A wooden TV, scanlines and all','#3d4a3f','#39ff5a','#8a5a30','VT323'],
  ['tv90','90s TV','A silver nineties set on a glass stand','#23252f','#7db4ff','#111218','VT323'],
  ['bed80','80s Bedroom','Wood panelling, posters and a lava lamp','#5a341c','#ffb347','#2a170b','VT323'],
  ['fire','Fireside','A stone fireplace with a real flickering fire','linear-gradient(120deg,#123528,#6b2410)','#ffb050','#10231c','VT323'],
  ['xmas','Christmas Room','A lit tree, a log fire and snow at the windows','linear-gradient(120deg,#6b1016,#0f4a2a)','#ffcf6a','#210c0e','VT323'],
  ['cabin','Log Cabin','A cosy old cabin, with snow falling outside','linear-gradient(120deg,#3a2010,#1c3a5a)','#ffb066','#1d120a','VT323'],
  ['space','Space Room','A starship lounge with planets outside the windows','linear-gradient(120deg,#060a24,#23357a)','#6fb8ff','#0a0f2c','VT323'],
  ['horror','Horror Den','Halloween: orange lights, carved pumpkins and candles','linear-gradient(120deg,#160a08,#5a1f10)','#ff8a2a','#170d0b','VT323'],
  ['den','School Den','Sunset blinds, a boombox and a lava lamp','linear-gradient(120deg,#8a3a22,#d98a4a)','#ffb45c','#3a1d16','VT323'],
  ['penthouse','Top Floor','A neon city of the future, with flying cars','linear-gradient(120deg,#1a0b45,#b0307a)','#4fe6ff','#14102e','VT323'],
  ['city','Rainy City','A wet neon night through the window','linear-gradient(120deg,#081028,#4a1030)','#ff4f7a','#0b0f1a','VT323'],
  ['neon','Neon Bedroom','Neon signs and fairy lights','linear-gradient(120deg,#5b1247,#123a6b)','#ff4fa3','#140d26','VT323'],
  ['board','Departures','An airport flip board','#0b0b0c','#ffc51a','#ffc51a','VT323'],
  ['cinema','Cinema','A huge picture that follows you','#000','#fff','#777','Bebas Neue'],
  ['wall','Poster Wall','Nothing but big posters','#08080a','#eee','#27d3a2','sans-serif'],
  ['magazine','Magazine','Cream pages and serif headlines','#f3ede2','#191512','#c2261f','Playfair Display']];
var HERO={cinema:1,magazine:1};
/* the train only exists as a room all round you, so it is offered only by a glasses app that carries it */
if(window.Native&&Native.rooms&&String(Native.rooms()).split(',').indexOf('train')>=0)LOOKS.splice(LOOKS.findIndex(function(x){return x[0]==='cabin'})+1,0,
  ['train','Winter Train','Snowy mountains, a Christmas village and the sea go past','linear-gradient(120deg,#4a1c0c,#1d3b63)','#ffc87a','#1c0f08','VT323']);
function look(){var v;try{v=JSON.parse(localStorage.getItem('look'))}catch(e){}return LOOKS.some(function(x){return x[0]===v})?v:'classic'}
/* scanlines and room lights, changed on the spot */
var SCANS=['Normal','Thin','Off'],LIGHTS=['Full','Dim','Dark'];
function setting(k){var n=+stored(k)||0;return n>0&&n<3?n:0}
function applyRoom(){var h=document.documentElement.classList,a=setting('scan'),b=setting('lights');
  h.toggle('scan-thin',a===1);h.toggle('scan-off',a===2);h.toggle('lit-1',b===1);h.toggle('lit-2',b===2);
  if(window.Native&&Native.lights)Native.lights(b)}
function cycle(k){keep(k,(setting(k)+1)%3);applyRoom();
  var b=document.getElementById('opt-'+k);if(b)b.textContent=k==='scan'?scanText():lightText()}
function scanText(){return'Scanlines: '+SCANS[setting('scan')]}
function lightText(){return'Lights: '+LIGHTS[setting('lights')]}
applyRoom();
function applyLook(){var b=document.body,v=look();LOOKS.forEach(function(x){b.classList.remove('look-'+x[0])});b.classList.remove('themed','spot');
  b.classList.add('look-'+v);if(v!=='classic')b.classList.add('themed')}
function setLook(v){try{localStorage.setItem('look',JSON.stringify(v))}catch(e){}applyLook()}
function lookTile(x){return'<div style="position:absolute;left:0;top:0;right:0;bottom:0;padding:22px;background:'+x[3]+';color:'+x[4]+'"><b style="font-family:\''+x[6]+'\'">'+x[1]+(x[0]===look()?' ✓':'')+'</b><small>'+x[2]+'</small><i style="background:'+x[5]+'"></i><i style="background:'+x[4]+';opacity:.35"></i><i style="background:'+x[5]+';opacity:.6"></i></div>'}
var spot=document.createElement('div');spot.id='spot';document.body.appendChild(spot);var spotKey=null;
function showSpot(f){if(!f||spotKey===f.key)return;spotKey=f.key;
  spot.innerHTML='<div class="art"></div><div class="fade"></div>'+(f.wide?'':'<img src="'+esc(f.pic)+'">')+'<div class="words"><h1>'+esc(f.title)+'</h1><small>'+esc(f.sub||'')+'</small><p>'+esc(f.text||'')+'</p></div>';
  var a=spot.firstChild;a.style.backgroundImage='url("'+String(f.wide||f.pic).replace(/["\\\n]/g,'')+'")';if(!f.wide){a.style.filter='blur(14px) brightness(.55)'}}

/* scene looks: draw the row you're on as a crate, a telly, a board and so on */
var STAGE={crate:1,table:1,board:1,wheel:1}, VERT={board:1,wheel:1}, stageOn=false, stageRow=null, stageEls={};
var stage=document.createElement('div');stage.id='stage';document.body.appendChild(stage);
function mini(f){return f.t!==undefined?{title:f.t,pic:f.p,wide:/^[\w-]{11}$/.test(f.id)?'https://i.ytimg.com/vi/'+f.id+'/hqdefault.jpg':f.p,year:f.y,rating:f.r,sub:f.sub||[f.y,f.mn?Math.floor(f.mn/60)+'h '+(f.mn%60)+'m':'',f.r?'★ '+f.r:''].filter(Boolean).join('   •   ')}
  :{title:f.name,pic:f.poster,wide:/^tt/.test(f._id)?'https://images.metahub.space/background/medium/'+f._id+'/img':f.poster,year:f.year||'',rating:'',sub:[f.note,f.year].filter(Boolean).join('   •   ')}}
function css_(u){return'url("'+String(u||'').replace(/["\\\n]/g,'')+'")'}
function catName(row){var p=row[0].el.parentNode.previousElementSibling,n='';
  if(p)n=p.classList.contains('head')?p.firstElementChild.firstChild.textContent:/^H[12]$/.test(p.tagName)?p.textContent:'';
  if(!n){var h=view.querySelector('h1');n=h?h.textContent:''}return n}
function place(v,i,d){var side=d<0?-1:1,far=Math.abs(d);
  if(v==='crate')return d<0?'translateY(420px)':d?'translateY('+(-d*30)+'px) scale('+(1-d*.04)+')':'translate(810px,-130px) rotate(4deg) scale(1.08)';
  if(v==='table'){var n=i%10,x=130+(n%5)*345+((i*53)%50-25),y=185+Math.floor(n/5)*440+((i*31)%40-20),a=(i*47)%17-8;
    return'translate('+x+'px,'+y+'px) '+(d?'rotate('+a+'deg)':'rotate(0deg) scale(1.22)')}
  if(v==='board')return'';
  if(v==='wheel')return'translate('+Math.round(-far*far*2)+'px,'+d*96+'px) rotate('+d*3.2+'deg)'+(d?'':' scale(1.08)');
  return''}
function isCards(x){return!!(x&&x[0]&&x[0].el._film)}
function isMenu(x){return!!(x&&x[0]&&x[0].el.parentNode.classList.contains('nav'))}
var menubar=document.createElement('div');menubar.id='menubar';document.body.appendChild(menubar);
function paintMenu(){var menu=isMenu(grid[0])&&view.querySelector('.nav')?grid[0]:null;
  menubar.style.display=menu?'flex':'none';if(!menu)return;
  menubar.innerHTML=menu.map(function(m,i){return'<span class="'+(m.el.classList.contains('on')?'on ':'')+(r===0&&i===c?'focus':'')+'">'+m.el.innerHTML+'</span>'}).join('')}
new MutationObserver(function(){if(!view.querySelector('.nav'))menubar.style.display='none'}).observe(view,{childList:true});
function paintStage(){paintMenu();var v=look(),menu=isMenu(grid[0])?grid[0]:null,onMenu=!!(menu&&r===0),row=grid[r],at=c;
  if(TVS[v])vcrBrowse(onMenu,row,at);
  if(onMenu){row=grid.filter(isCards)[0];at=row?Math.min(row.pos||0,row.length-1):0}
  var cell=isCards(row)&&row[at];stageOn=!!(STAGE[v]&&cell);stage.style.display=stageOn?'block':'none';if(!stageOn)return;
  if(row.more)row.more(at+14);
  if(stageRow!==row||stage.className!==v){stageRow=row;stageEls={};stage.className=v;
    stage.innerHTML='<div class="art"></div>'+'<div class="well"></div>'+(v==='crate'?'<div class="box"></div>':'')+(v==='wheel'?'<div class="big"></div>':'')+
      '<div class="cat">'+esc(catName(row))+'</div><div class="help">'+(VERT[v]?'▲ ▼ films    ◀ ▶ change list':'◀ ▶ films    ▲ ▼ change list')+'</div><div class="say"><b></b><small></small></div>'}
  var well=stage.querySelector('.well'),from=at,to=at;
  if(v==='crate'){from=at-1;to=at+7}else if(v==='table'){from=at-at%10;to=from+9}else if(v==='board'){from=Math.max(0,Math.min(at-5,row.length-11));to=from+10}else if(v==='wheel'){from=at-4;to=at+4}
  from=Math.max(0,from);to=Math.min(row.length-1,to);
  Object.keys(stageEls).forEach(function(k){if(k<from||k>to){stageEls[k].remove();delete stageEls[k]}});
  for(var i=from;i<=to;i++){var f=row[i].el._film;if(!f)continue;var m=mini(f),d=i-at,e=stageEls[i];
    if(!e){e=stageEls[i]=document.createElement('div');e.className='it';
      if(v==='board')e.innerHTML='<span>'+esc(m.title)+'</span><em>'+esc([m.year,m.rating?'★'+m.rating:''].filter(Boolean).join('  '))+'</em>';
      else if(v==='wheel')e.textContent=m.title;
      else{e.style.backgroundImage=css_(m.pic);if(v==='table')e.innerHTML='<span>'+esc(m.title)+'</span>'}
      well.appendChild(e)}
    e.classList.toggle('on',!d);
    if(v==='board')e.style.top=(180+(i-from)*78)+'px';else e.style.transform=place(v,i,d);
    e.style.zIndex=v==='crate'&&!d?250:100-Math.abs(d);
    if(v==='crate')e.style.opacity=d<0?0:1}
  var now=mini(cell.el._film);stage.querySelector('.help').textContent=onMenu?'◀ ▶ menu    ▼ into the films':(VERT[v]?'▲ ▼ films    ◀ ▶ change list    BACK menu':'◀ ▶ films    ▲ ▼ change list    BACK menu');stage.querySelector('.say b').textContent=now.title;stage.querySelector('.say small').textContent=now.sub;
  if(v==='board')stage.querySelector('.art').style.backgroundImage=css_(now.pic);
  if(v==='wheel'){stage.querySelector('.art').style.backgroundImage=css_(now.pic);stage.querySelector('.big').style.backgroundImage=css_(now.pic)}}
/* in the list-shaped looks, up and down walk the films and left and right change list */
/* each TV: its picture, where the screen is, and where the recorder's display is */
var TVS={train:{img:'train',x:610,y:362,w:700,h:388,r:14,v:[795,972,330,80]},xmas:{img:'xmas',x:612,y:245,w:697,h:386,r:14,v:[795,972,330,80],fire:[1678,563,349,315],snow:1},cabin:{img:'cabin',x:580,y:228,w:761,h:422,r:14,v:[795,972,330,80],fire:[1744,576,381,344],snow:1},telly:{img:'crt',x:112,y:44,w:1472,h:828,r:44,v:[1116,944,396,96]},tv90:{img:'tv90',x:288,y:60,w:1344,h:756,r:30,v:[1210,964,330,80]},
  bed80:{img:'bed80',x:480,y:220,w:960,h:540,r:26,v:[972,884,330,80]},fire:{img:'fire',x:190,y:170,w:1040,h:585,r:26,v:[738,876,330,80],fire:[1505,672,290,246]},space:{img:'space',x:540,y:360,w:840,h:472,r:26,v:[950,912,330,80]},horror:{img:'horror',x:690,y:170,w:1040,h:585,r:26,v:[1238,876,330,80]},den:{img:'den',x:190,y:170,w:1040,h:585,r:26,v:[738,876,330,80]},city:{img:'city',x:850,y:230,w:880,h:495,r:26,v:[1312,846,330,80],panes:[[40,40,354,254],[406,40,354,254],[40,306,354,594],[406,306,354,594]]},penthouse:{img:'penthouse',x:530,y:400,w:860,h:484,r:18,v:[795,932,330,80],sky:[[262,94,168,752],[452,94,1016,288],[1490,94,170,752],[452,382,58,464],[1410,382,58,464]],rain:[[262,94,168,752],[452,94,1016,288],[1490,94,170,752],[452,382,58,464],[1410,382,58,464]]},neon:{img:'neon',x:480,y:220,w:960,h:540,r:26,v:[972,884,330,80]}};
var dressed='';
/* glasses only: these rooms surround you, drawn by the app itself behind a plain screen */
var WRAP={train:'train',xmas:'xmas',cabin:'cabin',telly:'telly',tv90:'tv90',bed80:'bed80',fire:'fire',space:'space',horror:'horror',den:'den',penthouse:'top',city:'rain',neon:'neon'},WRAPGEO={x:360,y:230,w:1200,h:675,r:18},FLAT={};
/* a glasses app too old to list its rooms only has the first two */
function wraps(id){var n=window.Native,room=n&&n.room&&n.anchored()&&WRAP[id]||'';if(!room)return'';var has=n.rooms?String(n.rooms()).split(','):['top','rain'];return has.indexOf(room)<0?'':room}
function tvPicture(t){return PAGES+t.img+'.webp?v=21'}
function dressTv(){var id=look(),t=TVS[id],room=t?wraps(id):'',key=id+'/'+room;if(dressed===key)return;dressed=key;
  var h=document.documentElement;h.classList.toggle('wrap',!!room);h.classList.toggle('wrap-rain',room==='rain');h.classList.toggle('wrap-set',!!room&&room!=='rain'&&room!=='top');
  if(window.Native&&Native.room){Native.room(room);Native.lights(setting('lights'))}
  if(!t)return;
  if(WRAP[id]){if(!FLAT[id])FLAT[id]=Object.assign({},t);Object.assign(t,FLAT[id],room?WRAPGEO:{})}
  var s=document.documentElement.style;
  s.setProperty('--tx',t.x+'px');s.setProperty('--ty',t.y+'px');s.setProperty('--tw',t.w+'px');s.setProperty('--th',t.h+'px');s.setProperty('--tr',t.r+'px');s.setProperty('--ts',String(t.w/1920));
  crt.style.backgroundImage=room?'':'url('+tvPicture(t)+')';
  if(room){hangRain(crt.querySelector('.rain'),false);crt.querySelector('.rain').style.display='none';crt.querySelector('.flash').style.display='none';hangSnow(crt.querySelector('.snow'),null);hangCars(crt.querySelector('.sky'),null);crt.querySelector('.fire').style.display='none';return}
  var fl=crt.querySelector('.flash');fl.style.opacity=0;fl.style.display=t.panes?'block':'none';fl.style.backgroundImage=t.panes?'url('+PAGES+t.img+'_flash.webp?v=19)':'';
  var rn=crt.querySelector('.rain');var wet=t.panes||t.rain;rn.style.display=wet?'block':'none';rn.className='rain'+(t.rain?' fine':'');hangRain(rn,wet);hangSnow(crt.querySelector('.snow'),t.snow&&t.img);hangCars(crt.querySelector('.sky'),t.sky);var v=crt.querySelector('.vfd').style;v.left=t.v[0]+'px';v.top=t.v[1]+'px';v.width=t.v[2]+'px';v.height=t.v[3]+'px';
  var f=crt.querySelector('.fire').style;f.display=t.fire?'block':'none';if(t.fire){f.left=t.fire[0]+'px';f.top=t.fire[1]+'px';f.width=t.fire[2]+'px';f.height=t.fire[3]+'px'}}
/* flames for the fireplace: heat rises up a small grid and cools as it goes, drawn stretched over the hearth */
var FW=58,FH=50,heat=new Uint8Array(FW*FH),fireImg=null,HUE=[];
for(var h_=0;h_<37;h_++){var q=h_/36;HUE.push([Math.min(255,q*640),Math.max(0,Math.min(235,q*q*330-20)),Math.max(0,q*q*q*190-60),Math.min(235,Math.max(0,q*430-40))])}
function burn(){var t=TVS[look()],b=document.body;if(!t||!t.fire||document.hidden||!(b.classList.contains('tv')||b.classList.contains('crt')))return;
  var g=crt.querySelector('.fire').getContext('2d'),x,y,i;if(!fireImg)fireImg=g.createImageData(FW,FH);
  for(x=0;x<FW;x++){var mid=1-Math.pow(Math.abs(x-FW/2)/(FW/2),3);heat[(FH-1)*FW+x]=Math.max(0,Math.round(36*mid-(Math.random()<.3?14:0)))}
  for(y=1;y<FH;y++)for(x=0;x<FW;x++){i=y*FW+x;var d=(Math.random()*3)|0,to=i-FW+d-1,v=heat[i]-(Math.random()<.62?1:0)-(Math.random()<.16?2:0);heat[to<0?i-FW:to]=v>0?v:0}
  for(i=0;i<FW*FH;i++){var c=HUE[heat[i]];fireImg.data[i*4]=c[0];fireImg.data[i*4+1]=c[1];fireImg.data[i*4+2]=c[2];fireImg.data[i*4+3]=c[3]}
  g.putImageData(fireImg,0,0)}
setInterval(burn,70);
/* rainy city: rain falling past the window, and now and then lightning that lights the whole room.
   The drops are drawn once and then slid down the glass by the graphics chip, so it stays smooth while a film plays */
var strikeAt=0,flashes=[];
function rainSheet(n,len,alpha){var cv=document.createElement('canvas');cv.width=240;cv.height=1500;var g=cv.getContext('2d');g.lineCap='round';g.lineWidth=2;
  for(var i=0;i<n;i++){var x=Math.random()*240,y=Math.random()*1500,l=len*(.6+Math.random()),a=alpha*(.5+Math.random());g.strokeStyle='rgba(190,210,255,'+a+')';
    [-240,0,240].forEach(function(dx){[-1500,0,1500].forEach(function(dy){g.beginPath();g.moveTo(x+dx,y+dy);g.lineTo(x+dx-l*.16,y+dy+l);g.stroke()})})}
  return cv.toDataURL()}
var sheets=null;
function hangRain(box,panes){box.innerHTML='';if(!panes)return;sheets=sheets||[rainSheet(55,34,.34),rainSheet(70,20,.22)];
  panes.forEach(function(p){var w=el('div','pane','',box),s=w.style;s.left=p[0]+'px';s.top=p[1]+'px';s.width=p[2]+'px';s.height=p[3]+'px';
    sheets.forEach(function(u,n){var d=el('i','fall'+n,'',w);d.style.backgroundImage='url('+u+')';d.style.height=(p[3]+1500)+'px';d.style.width=(p[2]+240)+'px'})})}
/* snow outside the windows: two sheets of flakes sliding down behind the shape of the glass */
function snowSheet(n,size,alpha){var cv=document.createElement('canvas');cv.width=480;cv.height=480;var g=cv.getContext('2d');
  for(var i=0;i<n;i++){var x=Math.random()*480,y=Math.random()*480,r=size*(.6+Math.random()*.8);g.fillStyle='rgba(232,240,255,'+alpha*(.6+Math.random()*.4)+')';
    [-480,0,480].forEach(function(dx){[-480,0,480].forEach(function(dy){g.beginPath();g.arc(x+dx,y+dy,r,0,6.284);g.fill()})})}
  return cv.toDataURL()}
var flakes=null;
/* the mask is white wherever the outdoors shows, so nothing falls in front of the curtains or furniture */
function hangSnow(box,room){box.innerHTML='';if(!room){box.style.display='none';return}box.style.display='block';
  var m='url('+PAGES+room+'_snow.png?v=22)';box.style.webkitMaskImage=box.style.maskImage=m;box.style.webkitMaskSize=box.style.maskSize='1920px 1080px';
  flakes=flakes||[snowSheet(60,1.5,.75),snowSheet(22,2.8,.95)];flakes.forEach(function(u,n){el('i','flake'+n,'',box).style.backgroundImage='url('+u+')'})}
/* traffic a long way off: tiny lights streaming across the top of the window, one way on each level */
function farLane(seed,dir){var c=document.createElement('canvas');c.width=1200;c.height=16;var g=c.getContext('2d'),x=10,n=seed;
  function rnd(){n=(n*9301+49297)%233280;return n/233280}
  while(x<1170){var y=5+rnd()*5,w=4+rnd()*3,head=dir>0?x+w:x,tail=dir>0?x-13:x+w+13,t=g.createLinearGradient(head,0,tail,0),col=dir>0?'205,232,255':'255,128,96';
    t.addColorStop(0,'rgba('+col+',.75)');t.addColorStop(1,'rgba('+col+',0)');g.fillStyle=t;g.fillRect(Math.min(head,tail),y,Math.abs(head-tail),1.5);
    g.fillStyle='rgba('+col+',.28)';g.fillRect(head-3,y-1.5,6,4.5);g.fillStyle='#fff';g.fillRect(head-1,y,2,1.5);x+=26+rnd()*46}
  return c.toDataURL()}
function hangCars(box,sky){box.innerHTML='';if(!sky){box.style.display='none';return}box.style.display='block';
  box.style.clipPath="path('"+sky.map(function(r){return'M'+r[0]+' '+r[1]+'h'+r[2]+'v'+r[3]+'h-'+r[2]+'z'}).join('')+"')";
  [[116,1,75,.9,7],[142,-1,58,1,31],[172,1,96,.55,83]].forEach(function(l){var d=el('div','lane','',box),s=d.style;
    s.top=l[0]+'px';s.opacity=l[3];s.backgroundImage='url('+farLane(l[4],l[1])+')';s.animationName=l[1]>0?'farr':'farl';s.animationDuration=l[2]+'s'})}
function weather(){var t=TVS[look()],b=document.body;if(!t||!t.panes||document.hidden||!(b.classList.contains('tv')||b.classList.contains('crt'))){strikeAt=0;return}
  var now=Date.now();if(!strikeAt)strikeAt=now+2500;if(now>strikeAt){strikeAt=now+7000+Math.random()*13000;strike()}}
function strike(){var f=crt.querySelector('.flash');flashes.forEach(clearTimeout);
  flashes=[[0,.85,0],[90,.1,0],[190,1,0],[330,.55,.12],[470,0,.9]].map(function(s){return setTimeout(function(){f.style.transition=s[2]?'opacity '+s[2]+'s ease-out':'none';f.style.opacity=s[1]},s[0])})}
setInterval(weather,500);
var crt=document.createElement('div');crt.id='crt';crt.innerHTML='<div class="flash"></div><div class="rain"></div><div class="snow"></div><div class="sky"></div><canvas class="fire" width="58" height="50"></canvas><div class="vfd"></div><div class="dim"></div>';document.documentElement.appendChild(crt);
new MutationObserver(function(){var b=document.body,on=!!TVS[look()]&&(b.classList.contains('playing')||!!document.querySelector('iframe#player,iframe#trailer'));
  dressTv();var tv=!!TVS[look()]&&!on;if(b.classList.contains('tv')!==tv)b.classList.toggle('tv',tv);
  if(b.classList.contains('crt')!==on){b.classList.toggle('crt',on);vcrTick()}}).observe(document.body,{childList:true,attributes:true,attributeFilter:['class']});
/* the video recorder's display: seven-segment digits */
var SEG={0:'abcdef',1:'bc',2:'abged',3:'abgcd',4:'fgbc',5:'afgcd',6:'afgedc',7:'abc',8:'abcdefg',9:'abcdfg',C:'afed',H:'fegbc',' ':''};
var BARS={a:'5,0 29,0 24,7 10,7',b:'34,4 34,28 30,32 27,28 27,10',c:'34,34 34,58 27,52 27,34 30,31',d:'10,55 24,55 29,62 5,62',e:'0,34 4,31 7,34 7,52 0,58',f:'0,4 7,10 7,28 4,31 0,28',g:'6,31 10,28 24,28 28,31 24,35 10,35'};
function vfd(digits,left,right){var w=0,out='';
  digits.split('').forEach(function(ch){
    if(ch===':'){out+='<g transform="translate('+w+',0)" fill="#7dffdc"><rect x="3" y="17" width="7" height="8"/><rect x="1" y="39" width="7" height="8"/></g>';w+=20;return}
    out+='<g transform="translate('+w+',0)">'+'abcdefg'.split('').map(function(s){return'<polygon points="'+BARS[s]+'" fill="'+((SEG[ch]||'').indexOf(s)>=0?'#7dffdc':'rgba(125,255,220,.07)')+'"/>'}).join('')+'</g>';w+=44});
  return'<svg viewBox="0 0 396 96"><g transform="translate('+((396-w+10)/2+4)+',9) skewX(-5)">'+out+'</g><g fill="#7dffdc" font-family="sans-serif" font-size="17" font-weight="bold"><text x="14" y="89">'+left+'</text><text x="382" y="89" text-anchor="end">'+right+'</text></g></svg>'}
function vcrNow(){
  if(document.body.classList.contains('playing')){try{var av=webapis.avplay;return{s:av.getCurrentTime()/1000,p:av.getState()==='PAUSED'}}catch(e){return{s:0}}}
  var f=document.querySelector('iframe#player,iframe#trailer');if(!f)return null;
  if(f.sec===undefined){var m=f.src.match(/[?&]start=(\d+)/);f.sec=m?+m[1]:0;f.at=Date.now()}
  if(!f.paused)f.sec+=(Date.now()-f.at)/1000;f.at=Date.now();return{s:f.sec,p:f.paused}}
var vcrLast='';
function vcrTick(){if(!document.body.classList.contains('crt'))return;var v=vcrNow();if(!v)return;
  var s=Math.max(0,Math.floor(v.s||0)),two=function(n){return(n<10?'0':'')+n},m=Math.floor(s/60);
  var h=vfd(Math.floor(s/3600)+':'+two(m%60)+':'+two(s%60),v.p?'❚❚ PAUSE':'▶ PLAY',m+(m===1?' MINUTE':' MINUTES'));
  vcrShow(h)}
function vcrShow(h){if(h!==vcrLast)crt.querySelector('.vfd').innerHTML=vcrLast=h}
/* while browsing, the recorder shows where you are in the list */
function vcrBrowse(onMenu,row,at){if(document.body.classList.contains('crt'))return;var n=onMenu||!row?0:at+1;
  vcrShow(vfd('CH '+(n<10?'0':'')+n,'■ STOP',n&&isCards(row)?n+' OF '+row.length:'MENU'))}
setInterval(vcrTick,500);
if(TVS[look()])(new Image()).src=tvPicture(TVS[look()]);
function turn(k){return stageOn&&VERT[look()]&&isCards(grid[r])?({38:37,40:39,37:38,39:40}[k]||k):k}
applyLook();
document.addEventListener('visibilitychange',function(){if(!playing)return;
  try{if(document.hidden){saveProgress();webapis.avplay.suspend()}else webapis.avplay.restore()}catch(e){stop()}});

/* the glasses app is used on a touch screen: scroll with your finger as in any phone app, and tap to open */
if(TOUCH)(function(){
  var from=null,scrubbing=false;
  function press(k){document.dispatchEvent(new KeyboardEvent('keydown',{keyCode:k,bubbles:true}))}
  document.documentElement.classList.add('touch');
  var back_=document.createElement('div');back_.id='tback';back_.textContent='\u2039 Back';document.documentElement.appendChild(back_);
  /* head anchoring on or off (needs the glasses app built on 28 Dec or later) */
  var sizes=[];if(Native.resize)[['tsmall','Smaller',false],['tbig','Bigger',true]].forEach(function(x){
    var b=document.createElement('div');b.id=x[0];b.textContent=x[1];b.bigger=x[2];document.documentElement.appendChild(b);sizes.push(b)});
  var pin=null,mid=null;if(Native.anchor){pin=document.createElement('div');pin.id='tpin';document.documentElement.appendChild(pin)}
  if(Native.recentre){mid=document.createElement('div');mid.id='tmid';mid.textContent='Recentre';document.documentElement.appendChild(mid)}
  var opts=[['tscan','scan',scanText],['tlit','lights',lightText]].map(function(o){var b=document.createElement('div');b.id=o[0];b.textContent=o[2]();document.documentElement.appendChild(b);return{el:b,key:o[1],text:o[2]}});
  function pinText(on){pin.textContent='Anchor: '+(on?'On':'Off')}
  if(pin)pinText(Native.anchored());
  /* newer glasses app: it draws these buttons, and the headings, fixed in front of you instead of on the TV */
  var hud=Native.hud?'':null;
  if(hud!==null){
    document.documentElement.classList.add('hud');
    window.__hud=function(id){touched=true;
      if(id.indexOf('nav:')===0){if(trailerBox)closeTrailer();if(playing)stop();section(id.slice(4));return}
      var b=document.getElementById(id);if(b)tap(b)}}
  /* from build 60 the app fades these away by itself, so they can stay on offer while a film plays */
  var fades=+String(Native.version?Native.version():'').split('.').pop()>=60;
  function paintHud(clear){
    var top=[],low=[];
    if((fades||!playing)&&!menuItems&&!upNext&&!trailerBox&&key)top=[['Home'],['Films'],['TV Shows'],['Live'],['Search'],['Looks'],[whoName()]].map(function(t,n){return['nav:'+NAVS[n],t[0],nav===NAVS[n]]});
    if(!clear||fades){
      var add=function(b,label){if(b)low.push([b.id,label||b.textContent])};
      add(back_);
      if(TVS[look()])opts.forEach(function(o){add(o.el,o.text())});
      add(pin);if(Native.anchored())add(mid);sizes.forEach(function(b){add(b)})}
    var now_=JSON.stringify({top:top,low:low,raise:bar.style.display==='block'});
    if(now_!==hud){hud=now_;Native.hud(now_)}}
  setInterval(function(){var clear=playing&&!menuItems&&bar.style.display!=='block';
    back_.style.display=clear?'none':'block';if(pin)pin.style.display=clear?'none':'block';if(mid)mid.style.display=clear||!Native.anchored()?'none':'block';
    sizes.forEach(function(b){b.style.display=clear?'none':'block'});
    /* a screen made bigger than the display loses its edges, so pull the buttons in to where they still show */
    var z=Native.zoom?Math.max(1,Native.zoom()):1,ix=Math.round(960*(1-1/z)),iy=Math.round(540*(1-1/z));
    dressTv();
    opts.forEach(function(o){o.el.style.display=clear||!TVS[look()]?'none':'block';o.el.textContent=o.text();o.el.style.transform='translate('+ix+'px,'+-iy+'px)'});
    back_.style.transform='translate('+-ix+'px,'+iy+'px)';[pin,mid].concat(sizes).forEach(function(b){if(b)b.style.transform='translate('+-ix+'px,'+-iy+'px)'});
    if(hud!==null)paintHud(clear)},300);
  function tap(target){
    if(target===back_){
      /* on a first screen there is nothing to step back to: go to Home, or to the top of it, never out of the app */
      if(!playing&&!menuItems&&!trailerBox&&!upNext&&stack.length<2){if(nav!=='home')section('home');else view.scrollTop=0;return}
      press(10009);return}
    if(sizes.indexOf(target)>=0){Native.resize(target.bigger);return}
    if(mid&&target===mid){Native.recentre();return}
    for(var o=0;o<opts.length;o++)if(target===opts[o].el){cycle(opts[o].key);opts[o].el.textContent=opts[o].text();return}
    if(pin&&target===pin){var on=!Native.anchored();Native.anchor(on);pinText(on);return}
    if(upNext){press(13);return}
    if(menuItems){var rows=[].slice.call(menu.children),n=-1;rows.forEach(function(x,i){if(x.contains(target))n=i});
      if(n<0)closeMenu();else if(!menuItems[n].h){mi=n;press(13)}return}
    if(playing){var icons=bar.querySelector('.icons');
      if(icons&&icons.contains(target))for(var i=0;i<icons.children.length;i++)if(icons.children[i].contains(target)){if(seek)finish();openMenu(ICONS[i][0]);return}
      if(bar.style.display!=='block'){if(now&&now.ready){iconSel=-1;showBar()}return}
      iconSel=-1;press(13);return}
    /* the menu across the top is a picture of the menu row, so match it by position */
    if(menubar.contains(target)){[].forEach.call(menubar.children,function(x,n){if(x.contains(target))section(NAVS[n])});return}
    for(var y=0;y<grid.length;y++)for(var x=0;x<grid[y].length;x++)if(grid[y][x].el.contains(target)){r=y;c=x;focus();if(view.onfocusmove)view.onfocusmove();grid[y][x].go();return}}
  document.addEventListener('touchstart',function(e){var t=e.touches[0];scrubbing=false;
    from=e.touches.length===1?{x:t.clientX,y:t.clientY,el:e.target,at:Date.now()}:null},{passive:true});
  document.addEventListener('touchmove',function(e){if(!from||!playing||menuItems)return;e.preventDefault();
    var dx=e.touches[0].clientX-from.x;if(Math.abs(dx)<(scrubbing?150:90))return;scrubbing=true;from.x=e.touches[0].clientX;press(dx>0?39:37)},{passive:false});
  document.addEventListener('touchend',function(e){var f=from;from=null;if(!f)return;
    if(scrubbing){e.preventDefault();return}
    var t=e.changedTouches[0];if(Math.abs(t.clientX-f.x)>45||Math.abs(t.clientY-f.y)>45||Date.now()-f.at>700||f.el.tagName==='INPUT')return;
    e.preventDefault();touched=true;tap(f.el)},{passive:false});
  /* long rows carry on loading as you swipe along them */
  view.addEventListener('scroll',function(e){var box=e.target;if(box===view||box.scrollLeft+box.clientWidth<box.scrollWidth-900)return;
    grid.forEach(function(row){if(row.more&&row[0]&&row[0].el.parentNode===box)row.more(row.length+14)})},true);
})();
document.addEventListener('keydown',function(e){var k=playing?e.keyCode:turn(e.keyCode);touched=true;
  if(upNext){e.preventDefault();if(k===10009||k===413)cancelNext();else if(k===13||k===10252||k===415){autoCount=0;upNext.now()}return}
  if(playing)autoCount=0;
  if(typing){if(k===13||k===65376){e.preventDefault();typing.input.blur();typing.done()}else if(k===10009||k===65385){e.preventDefault();typing.input.blur();back()}return}
  e.preventDefault();
  if(trailerBox){if(k===10009||k===413)closeTrailer();else if(k===13||k===10252){trailerBox.paused=!trailerBox.paused;trailerBox.contentWindow.postMessage('toggle','*')}return}
  if(playing){var av=webapis.avplay;
    if(menuItems){menuKey(k);return}
    var shown=bar.style.display==='block';
    if(k===38||k===40){if(!now||!now.ready)return;
      iconSel=k===38&&shown?-1:(iconSel<0?0:iconSel);showBar(!!seek);return}
    if(shown&&iconSel>=0){
      if(k===37||k===39){iconSel=k===37?0:1;showBar();return}
      if(k===13){if(seek)finish();openMenu(ICONS[iconSel][0]);return}
      if(k===10009){hideBar();return}}
    if(k===10009||k===413)stop();
    else if(k===13||k===10252||k===415||k===19){if(!now||!now.ready)return;
      if(seek)playFromHere();
      else if(av.getState()==='PLAYING'){av.pause();say('Paused',true);showBar(true)}else{av.play();say('');showBar()}}
    else if(k===37||k===412)scrub(-1);
    else if(k===39||k===417)scrub(1);
    return}
  if(k===10009){var top=stack.length===1;
    if(top&&r>0){r=0;c=NAVS.indexOf(nav);view.scrollTop=0;focus()}
    else if(top&&nav!=='home')section('home');
    else if(!top&&grid[r]&&grid[r][0].s){r=0;c=0;view.scrollTop=0;focus()}
    else back()}
  else if(k===13){if(view.onfocusmove)view.onfocusmove();if(grid[r]&&grid[r][c])grid[r][c].go()}
  else if(k===38)move(-1);else if(k===40)move(1);
  else if(k===37){c--;focus()}else if(k===39){c++;focus()}
  if(k===13){return}
  if(k>=37&&k<=40&&view.onfocusmove)view.onfocusmove()});
try{['MediaPlayPause','MediaPlay','MediaPause','MediaStop','MediaRewind','MediaFastForward'].forEach(function(n){tizen.tvinputdevice.registerKey(n)})}catch(e){}
if(!key)signIn();else if(profiles().length>1)startPicker();else load();
