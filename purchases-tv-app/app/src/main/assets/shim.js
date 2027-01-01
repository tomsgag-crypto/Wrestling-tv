/* Stands in for the Samsung (Tizen) calls the shared app uses, and passes on the remote's buttons. */
window.tizen={
  application:{
    getCurrentApplication:function(){return{exit:function(){Native.exit()}}},
    getAppsInfo:function(){},
    getAppsContext:function(ok){ok([{appId:'youtube'}])},
    launchAppControl:function(c,id,ok,fail){
      var text=String(c.uri||'')+' '+c.data.map(function(d){return d.value.join(' ')}).join(' ');
      try{text+=' '+JSON.parse(c.data[0].value[0]).values}catch(e){}
      var v=text.match(/[?&\s"]v=([\w-]{11})/),t=text.match(/[&?]t=(\d+)/);
      if(v&&Native.youtube(v[1],t?+t[1]:0))ok();else fail()}},
  ApplicationControlData:function(key,value){this.key=key;this.value=value},
  ApplicationControl:function(op,uri,mime,category,data){this.uri=uri;this.data=data||[]}
};
function remote(k){
  var e=new KeyboardEvent('keydown',{bubbles:true,cancelable:true});
  Object.defineProperty(e,'keyCode',{get:function(){return k}});
  var before=document.activeElement;
  (before||document.body).dispatchEvent(e);
  var now=document.activeElement;
  if(now&&now.tagName==='INPUT'&&now!==before)Native.keyboard();
}
var isAway=false;
Object.defineProperty(document,'hidden',{get:function(){return isAway}});
function away(x){if(x===isAway)return;isAway=x;document.dispatchEvent(new Event('visibilitychange'))}
