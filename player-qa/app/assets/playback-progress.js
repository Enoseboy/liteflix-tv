/* QA checkpoint: only continuous advancing playback samples can write resume. */
(function (g, f) {
  const api=f();
  if(typeof module==='object'&&module.exports)module.exports=api;
  else g.LiteFlixProgress=api;
})(typeof window==='undefined'?globalThis:window, function () {
  function create(start=0) {
    let checkpoint=Number.isFinite(start)&&start>=0?start:0, last=null;
    return {
      value:()=>checkpoint,
      reset:()=>{last=null;},
      sample(time, active, seeking) {
        if (!active || seeking || !Number.isFinite(time) || time<0) {last=null;return checkpoint;}
        if(last!==null && time-last>.001 && time-last<=1.0)checkpoint=time;
        last=time;
        return checkpoint;
      }
    };
  }
  function boundSeek(current,delta,duration) {
    if(![current,delta,duration].every(Number.isFinite)||duration<=0)return null;
    return Math.max(0,Math.min(Math.max(0,duration-.25),current+delta));
  }
  return {create,boundSeek};
});
