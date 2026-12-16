/* LiteFlix TV local library, deliberately independent of playback and cloud. */
(function (global) {
  'use strict';
  const KEY = 'liteflix-tv-library-state-v1';
  const SCHEMA = 1;
  const MAX_SECONDS = 7 * 24 * 3600;
  const ordinal = (a,b) => a < b ? -1 : a > b ? 1 : 0;
  const own = (object,key) => Object.prototype.hasOwnProperty.call(object,key);
  const keysEqual = (object, keys) => object !== null && typeof object === 'object' &&
    Object.keys(object).length === keys.length && keys.every(k => own(object,k));
  function id(raw) {
    const v = typeof raw === 'number' && Number.isSafeInteger(raw) && raw >= 0 ? String(raw) : raw;
    return typeof v === 'string' && /^[A-Za-z0-9][A-Za-z0-9:._-]{0,95}$/.test(v) ? v : null;
  }
  const entryKey = (item,episode) => JSON.stringify([item,episode]);
  const blank = () => ({schema:SCHEMA, seq:0, favorites:[], history:[]});
  const validTime = value => Number.isSafeInteger(value) && value >= 0;
  const validOrder = (value, maximum) => Number.isSafeInteger(value) && value >= 1 && value <= maximum;
  const validDuration = value => Number.isFinite(value) && value > 0 && value <= MAX_SECONDS;
  function validRow(row, seq, seen, type) {
    const fav = type === 'favorites';
    const fields = fav ? ['itemId','updatedAt','seq'] :
      ['itemId','episodeId','positionSeconds','durationSeconds','completed','updatedAt','seq'];
    if (!keysEqual(row,fields) || !id(row.itemId) || id(row.itemId) !== row.itemId ||
        !validTime(row.updatedAt) || !validOrder(row.seq,seq)) return false;
    if (!fav && ((row.episodeId !== null && id(row.episodeId) !== row.episodeId) ||
          (row.itemId.startsWith('tv:') && row.episodeId === null) ||
          !validDuration(row.durationSeconds) || !Number.isFinite(row.positionSeconds) ||
          row.positionSeconds <= 0 || row.positionSeconds > row.durationSeconds ||
          typeof row.completed !== 'boolean')) return false;
    const key = fav ? row.itemId : entryKey(row.itemId,row.episodeId);
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  }
  function decode(raw) {
    if (raw === null) return blank();
    const data = JSON.parse(raw);
    if (!keysEqual(data, ['schema','seq','favorites','history']) || data.schema !== SCHEMA ||
        !validTime(data.seq) || !Array.isArray(data.favorites) || !Array.isArray(data.history)) return null;
    const fav = new Set(), hist = new Set();
    if (!data.favorites.every(row=>validRow(row,data.seq,fav,'favorites')) ||
        !data.history.every(row=>validRow(row,data.seq,hist,'history'))) return null;
    return data;
  }
  function builtinStorage() {
    try { return global.localStorage; } catch (_) { return null; }
  }
  const rowOrder = (a,b) => (b.seq - a.seq) || ordinal(a.itemId,b.itemId) || ordinal(a.episodeId || '',b.episodeId || '');
  const copy = row => ({...row});
  const norm = value => typeof value === 'string' ?
    value.slice(0,256).normalize('NFKC').toLowerCase().replace(/[\p{P}\p{S}]+/gu,' ').replace(/\s+/g,' ').trim() : '';
  const compact = value => value.replace(/\s+/g,'');
  function aliasValues(row) {
    return [...(Array.isArray(row.aliases) ? row.aliases.slice(0,32) : [row.aliases]),
      row.alias,row.originalTitle,row.original_name].map(norm).filter(Boolean);
  }
  function indexCatalog(catalog) {
    const seen = new Set(), output = [];
    if (!Array.isArray(catalog)) return output;
    for (const row of catalog) {
      if (!row || typeof row !== 'object') continue;
      const itemId = id(row.itemId ?? row.key ?? row.id);
      const rawTitle = row.title ?? row.name;
      const title = typeof rawTitle === 'string' ? rawTitle.slice(0,256).trim() : '';
      if (!itemId || !title || seen.has(itemId) || !norm(title)) continue;
      seen.add(itemId);
      const year = /^[0-9]{4}$/.test(String(row.year ?? '')) ? String(row.year) : '';
      const primary = compact(norm(title));
      const aliases = [...new Set(aliasValues(row).map(compact))].filter(a => a !== primary);
      output.push({itemId,title,year,primary,aliases,
        kind: row.kind === 'tv' || row.type === 'tv' || itemId.startsWith('tv:') ? 'tv' : 'movie'});
    }
    return output;
  }
  function matchScore(row, query, tokens) {
    if (row.primary === query) return 140;
    if (row.aliases.includes(query)) return 125;
    if (row.primary.startsWith(query)) return 110;
    if (row.aliases.some(a=>a.startsWith(query))) return 95;
    if (row.primary.includes(query)) return 84;
    if (row.aliases.some(a=>a.includes(query))) return 73;
    if (!tokens.every(t=>row.primary.includes(t)||row.aliases.some(a=>a.includes(t))||row.year===t)) return 0;
    return 58 + tokens.filter(t=>row.primary.includes(t)).length;
  }
  function limit(value, defaultValue, cap) {
    return Number.isInteger(value) && value >= 0 ? Math.min(value,cap) : defaultValue;
  }

  function create(options = {}) {
    const storage = own(options,'storage') ? options.storage : builtinStorage();
    const key = typeof options.storageKey === 'string' && options.storageKey.length ? options.storageKey : KEY;
    const now = typeof options.now === 'function' ? options.now : Date.now;
    const favoriteCap = limit(options.favoriteCap,600,5000);
    const historyCap = limit(options.historyCap,1500,10000);
    let indexed = indexCatalog(options.catalog);
    let lastRaw = null, blocked = '', failure = '', data = blank();
    if (!storage || typeof storage.getItem !== 'function' || typeof storage.setItem !== 'function') blocked='storage-unavailable';
    else {
      try {
        lastRaw = storage.getItem(key);
        if (lastRaw !== null && typeof lastRaw !== 'string') blocked = 'storage-unavailable';
        else {
          try {
            const decoded=decode(lastRaw);
            if (decoded) data=decoded; else blocked='unknown-schema';
          } catch (_) { blocked='corrupt-data'; }
        }
      } catch (_) { blocked='storage-unavailable'; }
    }
    const status = () => ({mode:blocked || failure ? 'memory' : 'persistent',
      reason:blocked || failure || null, storageKey:key});
    function persist(next) {
      data=next;
      if (blocked) return false;
      try {
        if (storage.getItem(key) !== lastRaw) {
          blocked='storage-changed';
          return false; // Never overwrite another session's or unknown external data.
        }
        const encoded = JSON.stringify(data);
        storage.setItem(key,encoded);
        lastRaw=encoded; failure='';
        return true;
      } catch (_) {
        failure='write-failed';
        return false; // The current tab remains useable; stored original bytes are untouched.
      }
    }
    function result(fields,persisted) {return {ok:true,...fields,persisted};}
    function stamp() { try { const v=now();return validTime(v) ? v : 0; } catch (_) { return 0; } }
    function nextSeq() { return data.seq < Number.MAX_SAFE_INTEGER ? data.seq+1 : 0; }
    function toggleFavorite(input){
      const itemId=id(input);
      if (!itemId) return {ok:false,reason:'invalid-item'};
      const active=!data.favorites.some(x=>x.itemId===itemId);
      if (active && data.favorites.length >= favoriteCap) return {ok:false,reason:'favorites-limit'};
      const seq=nextSeq();if (!seq) return {ok:false,reason:'sequence-limit'};
      const favorites=active ? [...data.favorites,{itemId,updatedAt:stamp(),seq}] :
        data.favorites.filter(x=>x.itemId!==itemId);
      return result({itemId,active},persist({...data,seq,favorites}));
    }
    function listFavorites(options = {}) {
      return data.favorites.slice().sort(rowOrder).slice(0,limit(options.limit,data.favorites.length,5000))
        .map(row=>({...row,focusKey:'tv-favorite:'+row.itemId}));
    }
    function isFavorite(input) { return data.favorites.some(row=>row.itemId===id(input)); }

    function recordConfirmedProgress(sample) {
      if (!sample || sample.confirmed !== true) return {ok:false,reason:'unconfirmed'};
      const itemId=id(sample.itemId);
      const episodeId=sample.episodeId == null ? null : id(sample.episodeId);
      if (!itemId || (sample.episodeId != null && !episodeId) ||
         ((itemId.startsWith('tv:') || sample.kind === 'tv') && episodeId === null)) return {ok:false,reason:'invalid-identity'};
      const raw=sample.positionSeconds, duration=sample.durationSeconds;
      if (!validDuration(duration) || !Number.isFinite(raw) || raw <= 0 || raw > duration + .25)
        return {ok:false,reason:'invalid-progress'};
      const positionSeconds=Math.min(duration,Math.round(raw*1000)/1000);
      if (positionSeconds <= 0) return {ok:false,reason:'invalid-progress'};
      const previous=data.history.find(x=>entryKey(x.itemId,x.episodeId)===entryKey(itemId,episodeId));
      const near=(duration-positionSeconds <= 120 && positionSeconds/duration >= .95);
      const ended=sample.ended===true && positionSeconds/duration >= .9 && duration-positionSeconds<=20;
      const completed=near || ended || (previous?.completed === true && sample.replay !== true);
      if (!previous && data.history.length >= historyCap) return {ok:false,reason:'history-limit'};
      if (previous && previous.positionSeconds === positionSeconds && previous.durationSeconds === duration &&
          previous.completed === completed) return result({entry:copy(previous),changed:false}, !blocked && !failure);
      const seq=nextSeq();if (!seq) return {ok:false,reason:'sequence-limit'};
      const row={itemId,episodeId,positionSeconds,durationSeconds:duration,completed,updatedAt:stamp(),seq};
      const history=data.history.filter(x=>x!==previous).concat(row);
      return result({entry:copy(row),changed:true},persist({...data,seq,history}));
    }
    function listHistory(options = {}) {
      const filter=options.itemId === undefined ? null : id(options.itemId);
      if (options.itemId !== undefined && !filter) return [];
      return data.history.filter(x=>!filter || x.itemId===filter).sort(rowOrder)
        .slice(0,limit(options.limit,data.history.length,10000)).map(row=>({...row,
          focusKey:'tv-history:'+encodeURIComponent(entryKey(row.itemId,row.episodeId))}));
    }
    function listContinue(options = {}) {
      const seen=new Set(), ongoing=[];
      for (const row of data.history.slice().sort(rowOrder)) {
        if (seen.has(row.itemId)) continue;
        seen.add(row.itemId); // a completed latest episode never resurrects an older unfinished entry
        if (!row.completed) ongoing.push({...row,focusKey:'tv-continue:'+row.itemId});
      }
      return ongoing.slice(0,limit(options.limit,ongoing.length,10000));
    }
    // Without episodeId, remove the item group. An explicit null removes only the movie row.
    function removeHistory(input, episodeId) {
      const itemId=id(input);
      const only=episodeId !== undefined;
      const ep=episodeId == null ? null : id(episodeId);
      if (!itemId || (episodeId != null && !ep)) return {ok:false,reason:'invalid-identity'};
      const history=data.history.filter(x=> x.itemId !== itemId || (only && x.episodeId !== ep));
      const removed=data.history.length-history.length;
      return result({removed}, removed ? persist({...data,history}) : !blocked && !failure);
    }
    function clearHistory() {
      const removed=data.history.length;
      return result({removed}, removed ? persist({...data,history:[]}) : !blocked && !failure);
    }
    function search(raw, options = {}) {
      const q=norm(raw);
      if (!q) return [];
      const tokens=[...new Set(q.split(' '))].slice(0,16);
      if (!tokens.length) return [];
      const query=compact(q);
      return indexed.map(row=>({row,score:matchScore(row,query,tokens)})).filter(x=>x.score>0)
        .sort((a,b)=>(b.score-a.score)||ordinal(a.row.itemId,b.row.itemId)).slice(0,limit(options.limit,60,200))
        .map(({row,score})=>({itemId:row.itemId,title:row.title,year:row.year,kind:row.kind,score,focusKey:'tv-search:'+row.itemId}));
    }
    function replaceCatalog(rows) { indexed=indexCatalog(rows);return indexed.length; }
    return {status,toggleFavorite,isFavorite,listFavorites,recordConfirmedProgress,
      listHistory,removeHistory,clearHistory,listContinue,search,replaceCatalog};
  }
  const api={create,KEY,SCHEMA};
  if (typeof module === 'object' && module.exports) module.exports=api;
  else global.LiteFlixTVLibrary=api;
})(typeof window === 'undefined' ? globalThis : window);

