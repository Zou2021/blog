/* Navigation keeps the current document readable until the browser commits the next one. */
(function(win,doc){
    'use strict';
    if(win.BlogNavigation)return;
    var timer = 0, pending = '', notice = null;
    var feedbackTimer = 0, indicator = null;
    function clearFeedback() {
        win.clearTimeout(feedbackTimer);
        feedbackTimer = 0;
        if (indicator) { indicator.remove(); indicator = null; }
    }
    function scheduleFeedback() {
        if (feedbackTimer || indicator) return;
        // Delay only the hint. Navigation and document rendering never wait for it.
        feedbackTimer = win.setTimeout(function () {
            feedbackTimer = 0;
            indicator = doc.createElement('div');
            indicator.className = 'blog-navigation-status';
            indicator.setAttribute('role', 'status');
            indicator.innerHTML =
                '<svg aria-hidden="true" viewBox="0 0 42 28" width="42" height="28">' +
                    '<g class="blog-navigation-boat">' +
                        '<path d="M8 15 20 3l2 12 12-3-6 10-13 1Z" fill="currentColor"/>' +
                        '<path d="m8 15 12-12 2 12-7 8Z" fill="var(--boat-fold)"/>' +
                        '<path d="m8 15 14 0 12-3-19 11Z" fill="currentColor" opacity=".55"/>' +
                    '</g>' +
                    '<path d="M2 24q5-2 10 0t10 0 10 0 8 0" fill="none" stroke="currentColor" opacity=".55"/>' +
                '</svg><span>正在打开…</span>';
            (doc.body || doc.documentElement).appendChild(indicator);
        }, 180);
    }
    win.addEventListener('pagehide', function () {
        win.clearTimeout(timer);
        timer = 0;
        clearFeedback();
    });
    function emit(name){doc.dispatchEvent(new CustomEvent('blog:navigation-'+name));}
    function reveal(){
        var overlay=doc.getElementById('initialPageLoader');
        if(overlay){overlay.classList.remove('is-leaving');overlay.classList.add('hidden');}
        doc.querySelectorAll('.page-content-wrapper').forEach(function(el){el.classList.add('loaded');});
    }
    function dismiss(){if(notice){notice.remove();notice=null;}}
    function end(){win.clearTimeout(timer);timer=0;pending='';clearFeedback();reveal();emit('end');}
    function fail(message){
        var retry=pending;doc.documentElement.classList.add('site-navigation-restored');end();dismiss();
        if(!doc.body){doc.addEventListener('DOMContentLoaded',function(){fail(message);},{once:true});return;}
        notice=doc.createElement('div');notice.className='site-navigation-error';notice.setAttribute('role','alert');
        var text=doc.createElement('span');text.textContent=message||'页面跳转未完成，已恢复当前页面。请检查网络后重试。';notice.appendChild(text);
        var again=doc.createElement('button');again.type='button';again.textContent=retry?'重试打开':'刷新当前页';again.onclick=function(){dismiss();if(retry){begin(retry);win.location.assign(retry);}else win.location.reload();};notice.appendChild(again);
        var close=doc.createElement('button');close.type='button';close.textContent='留在本页';close.onclick=dismiss;notice.appendChild(close);doc.body.appendChild(notice);emit('recover');
    }
    function begin(href){
        dismiss();
        pending = href || '';
        if (!timer) { scheduleFeedback(); emit('start'); }
        win.clearTimeout(timer);
        timer=win.setTimeout(function(){fail('页面仍未打开，当前内容已保留。请检查网络后重试。');},12000);
    }
    function target(link){
        if(!link||!link.href||link.hasAttribute('download')||link.hasAttribute('data-no-page-loader')||(link.target&&link.target!=='_self'))return null;
        var raw=link.getAttribute('href')||'';if(!raw||/^(?:javascript:|mailto:|tel:)/i.test(raw))return null;
        try{var url=new URL(link.href,win.location.href);return /^https?:$/.test(url.protocol)&&url.origin===win.location.origin?url:null;}catch(_){return null;}
    }
    doc.addEventListener('click',function(event){
        if(event.button!==0||event.metaKey||event.ctrlKey||event.shiftKey||event.altKey)return;
        var link=event.target.closest&&event.target.closest('a[href]'),url=target(link);if(!url)return;
        var current=new URL(win.location.href),same=url.pathname===current.pathname&&url.search===current.search;
        if(same){
            doc.documentElement.classList.add('site-navigation-restored');end();
            if(!url.hash){event.preventDefault();if(current.hash&&win.history)win.history.replaceState(null,'',current.pathname+current.search);emit('same-page');win.setTimeout(function(){if(win.airScrollPageToTop)win.airScrollPageToTop();else win.scrollTo({top:0,behavior:'smooth'});},0);}
            return;
        }
        if(win.navigator.onLine===false){event.preventDefault();pending=url.href;fail('网络已断开，当前页面已保留。连接网络后再试。');return;}
        // Observe the final outcome of every click handler; UI-only links must not start navigation.
        win.setTimeout(function(){if(!event.defaultPrevented)begin(url.href);},0);
    },true);
    doc.addEventListener('submit',function(event){var f=event.target;if(!f||f.target)return;try{if(new URL(f.action,win.location.href).origin!==win.location.origin)return;}catch(_){return;}win.setTimeout(function(){if(!event.defaultPrevented)begin('');},0);});
    win.addEventListener('pageshow',function(e){if(e.persisted){doc.documentElement.classList.add('site-navigation-restored');end();}});['hashchange','popstate'].forEach(function(type){win.addEventListener(type,function(){doc.documentElement.classList.add('site-navigation-restored');end();});});
    win.addEventListener('offline',function(){if(timer)fail('网络已断开，当前页面已保留。连接网络后再试。');});
    if(win.navigation&&win.navigation.addEventListener)win.navigation.addEventListener('navigateerror',function(event){
        // Rapid TOC clicks can supersede a same-document scroll without starting a page load.
        if(!timer && event.error && event.error.name==='AbortError')return;
        fail();
    });
    win.addEventListener('error',function(event){
        if(event.target&&event.target!==win){if(event.target.tagName!=='SCRIPT'&&!(event.target.tagName==='LINK'&&event.target.rel==='stylesheet'))return;try{if(new URL(event.target.src||event.target.href,win.location.href).origin!==win.location.origin)return;}catch(_){return;}}
        fail('页面部分功能加载失败，已保留当前内容。可刷新重试。');
    },true);
    if (doc.readyState === 'loading') {
        scheduleFeedback();
        doc.addEventListener('DOMContentLoaded', function () {
            if (!timer) clearFeedback();
        }, {once: true});
    }
    if (win.navigation && win.navigation.addEventListener) {
        win.navigation.addEventListener('navigate', function (event) {
            if (event.hashChange || event.downloadRequest != null || event.destination.sameDocument) return;
            var url = new URL(event.destination.url, win.location.href);
            if (url.origin === win.location.origin) begin(event.formData ? '' : url.href);
        });
    }
    win.AirPageTransition = {show:function(){ begin(''); }, hide:end};
    win.BlogNavigation={begin:begin,end:end,fail:fail};

})(window,document);
