/* Gets the newest app each time it opens; uses the last saved copy if that fails. */
(function(){
  var RAW='https://raw.githubusercontent.com/tomsgag-crypto/Wrestling-tv/tizen-purchases/';
  document.getElementById('view').textContent='Loading…';
  function get(file){return new Promise(function(done){
    var saved=localStorage.getItem('file:'+file), timer=setTimeout(function(){done(saved)},8000);
    fetch(RAW+file+'?t='+Date.now(),{cache:'no-store'}).then(function(r){if(!r.ok)throw 0;return r.text()}).then(function(text){
      clearTimeout(timer);try{localStorage.setItem('file:'+file,text)}catch(e){}done(text)},function(){clearTimeout(timer);done(saved)})})}
  Promise.all([get('style.css'),get('app.js')]).then(function(f){
    if(!f[0]||!f[1]){document.getElementById('view').textContent='Could not load the app. Check the internet connection and open it again.';return}
    var s=document.createElement('style');s.textContent=f[0];document.head.appendChild(s);
    var j=document.createElement('script');j.textContent=f[1];document.body.appendChild(j)});
})();
