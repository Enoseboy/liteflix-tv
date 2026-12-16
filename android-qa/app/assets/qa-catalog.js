/* A local, immutable catalogue of original synthetic metadata; never a provider adapter. */
(function(g,factory){
  const api=factory();
  if(typeof module==='object'&&module.exports)module.exports=api;
  else g.LiteFlixQaCatalog=api;
})(typeof window==='undefined'?globalThis:window,function(){
  'use strict';
  const original=[
    ['letters','星际来信','科幻 · 冒险','2026',0,62,'movies'],
    ['island','岛屿书店','剧情 · 治愈','2026',1,31,'series'],
    ['snow','雪线以南','纪录 · 自然','2025',2,74,'movies'],
    ['river','无声的河','剧情 · 悬疑','2026',3,18,'series'],
    ['yesterday','昨日未寄','剧情 · 生活','2025',4,43,'movies'],
    ['night','北城夜航','公路 · 剧情','2026',5,8,'movies'],
    ['forest','山海见闻','纪实 · 山林','2024',6,0,'series'],
    ['last','最后一站','短片 · 剧情','2026',7,0,'movies'],
    ['minute','晴雨一刻','纪录 · 人文','2026',0,0,'series'],
    ['rhythm','半拍之间','访谈 · 音乐','2025',1,0,'series'],
    ['pier','未眠码头','悬疑 · 剧情','2025',2,0,'movies'],
    ['dawn','春日影像','短片 · 自然','2026',3,0,'movies'],
    ['yard','小巷图鉴','纪录 · 人文','2026',4,0,'series'],
    ['light','晨光频道','自然观察 · 示意','频道',5,0,'live'],
    ['wave','海湾现场','城市生活 · 示意','频道',6,0,'live'],
    ['sky','行云纪实','人文记录 · 示意','频道',7,0,'live'],
  ];
  const searchKeys={letters:'xingji stars',island:'daoyu island',snow:'xuexian snow',river:'river he',forest:'shanhai forest'};
  const seed=original.map(([id,title,genre,date,tone,progress,type])=>(
    {id,title,genre,date,tone,progress,type,keywords:searchKeys[id]||''}
  ));
  const film=['深蓝时刻','风从这里来','边界以外','南方钟摆','午夜花房','返程手记','灯火落在桥上','失约的列车',
              '秋日空镜','黑夜邮差','零号公路','清晨散场','松林之外','明天见','返潮的信','那盏灯还亮着'];
  const series=['沿着海岸','天气来信','市集日记','无风计划','小小观察站','拾光菜单','书桌来客','星期日游记',
                '生长记录','空城航线','在山里面','云朵和信箱','月台七号','纸上旅程','日落之后','风里听见'];
  for(const [type,names] of [['movies',film],['series',series]])names.forEach((title,i)=>seed.push({
    id:type+'-qa-'+(i+1),title,genre:type==='movies'?'原创测试 · 电影':'原创测试 · 剧集',
    date:String(2024+i%3),tone:i%8,progress:0,type,keywords:'fixture '+(i+1)
  }));
  const fixture={source:'original_testing_metadata',revision:'tv-homeqa-0.4-20261216',items:seed};
  const keys=['date','genre','id','keywords','progress','title','tone','type'];
  const safeText=(s,max)=>typeof s==='string'&&s.length<=max&&!/[\x00-\x1f]/.test(s);
  function validate(raw){
    if (!raw||raw.source!=='original_testing_metadata'||!safeText(raw.revision,80)||!Array.isArray(raw.items)||!raw.items.length||
        raw.items.length>500||Object.keys(raw).sort().join(',')!=='items,revision,source')throw Error('offline QA catalogue only');
    const seen=new Set();
    return Object.freeze(raw.items.map((x)=>{
      if(!x||Object.keys(x).sort().join(',')!==keys.join(',')||!/^[-a-z0-9_]+$/.test(x.id)||x.id.length>44||
        !safeText(x.title,60)||!x.title.trim()||!safeText(x.genre,60)||!safeText(x.date,10)||!safeText(x.keywords,80)||
        !['movies','series','live'].includes(x.type)||!Number.isInteger(x.progress)||x.progress<0||x.progress>100||
        !Number.isInteger(x.tone)||x.tone<0||x.tone>7||seen.has(x.id))throw Error('invalid QA metadata entry');
      seen.add(x.id);
      return Object.freeze({...x});
    }));
  }
  const items=validate(fixture);
  function search(query){
    const q=String(query||'').trim().toLocaleLowerCase().slice(0,80);
    if(!q)return [];
    return items.filter(x=>(x.title+' '+x.keywords).toLocaleLowerCase().includes(q));
  }
  return {get:()=>items,revision:fixture.revision,search,validate};
});
