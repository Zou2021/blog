/* A permalink addresses one comment, independent of the currently selected page. */
(function(root,factory){
    var api=factory();
    if(typeof module==='object'&&module.exports)module.exports=api;
    else {root.CommentLinkShare=api;api.init(root,root.document);}
})(typeof window!=='undefined'?window:this,function(){
    'use strict';
    var ICON='<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.6 10.5 6.8-4M8.6 13.5l6.8 4"/></svg>';
    function positive(value){var n=Number(value);return Number.isSafeInteger(n)&&n>0?n:null;}
    function buildLink(id,thread,base){
        id=positive(id);thread=positive(thread)||id;if(!id)throw new Error('无法确认这条留言');
        var url=new URL(base);if(!/^https?:$/.test(url.protocol))throw new Error('链接地址无效');
        if(url.pathname==='/about')url.pathname='/links';url.search='';url.hash='';
        url.searchParams.set('commentId',id);url.searchParams.set('threadId',thread);return url.href;
    }
    function buttonHtml(id,thread){
        id=positive(id);thread=positive(thread)||id;if(!id)return '';
        return '<button type="button" class="comment-link-share" data-comment-id="'+id+'" data-thread-id="'+thread+'" title="复制这条留言的链接" aria-label="复制这条留言的链接">'+ICON+'<span class="comment-share-label">分享</span></button>';
    }
    function init(win,doc){
        if(!doc||doc.__commentLinkShareReady)return;doc.__commentLinkShareReady=true;
        var feedback=doc.createElement('div');feedback.className='comment-link-feedback';feedback.setAttribute('role','status');feedback.setAttribute('aria-live','polite');doc.body.appendChild(feedback);var timer;
        function say(text){feedback.textContent=text;feedback.classList.add('is-visible');win.clearTimeout(timer);timer=win.setTimeout(function(){feedback.classList.remove('is-visible');},2500);}
        function legacyCopy(url){
            var previous=doc.activeElement,x=win.pageXOffset||0,y=win.pageYOffset||0,bodyY=doc.body.scrollTop,field=doc.createElement('textarea');field.value=url;field.setAttribute('readonly','');field.style.cssText='position:fixed;left:-9999px;top:0;font-size:16px';doc.body.appendChild(field);field.select();
            var copied=false;try{copied=doc.execCommand('copy');}catch(_){}field.remove();
            if(previous&&previous.focus)try{previous.focus({preventScroll:true});}catch(_){previous.focus();}
            win.scrollTo(x,y);if(bodyY)doc.body.scrollTop=bodyY;
            return copied;
        }
        function manualCopy(button,url){
            var actions=button.closest('.cmt-heading')||button.closest('.actions'),old=actions&&actions.querySelector('.comment-share-fallback');if(old)old.remove();
            var box=doc.createElement('div');box.className='comment-share-fallback';box.setAttribute('role','group');box.setAttribute('aria-label','手动复制留言链接');
            var label=doc.createElement('label');label.textContent='自动复制未成功，请长按或选择下面的链接复制';var input=doc.createElement('input');input.readOnly=true;input.value=url;input.setAttribute('aria-label','这条留言的链接');label.appendChild(input);box.appendChild(label);
            var close=doc.createElement('button');close.type='button';close.textContent='关闭';close.onclick=function(){box.remove();button.focus();};box.appendChild(close);(actions||button.parentNode).appendChild(box);input.focus();input.select();say('复制未成功，可在下方手动复制链接');
        }
        doc.addEventListener('click',function(event){
            var button=event.target.closest&&event.target.closest('.comment-link-share');if(!button)return;
            event.preventDefault();var url;
            try{url=buildLink(button.dataset.commentId,button.dataset.threadId,win.location.href);}catch(error){say(error.message);return;}
            if(button.dataset.copying==='1')return;button.dataset.copying='1';
            var writing;
            try{writing=win.navigator.clipboard&&win.isSecureContext?win.navigator.clipboard.writeText(url):Promise.reject(new Error('Clipboard unavailable'));}catch(error){writing=Promise.reject(error);}
            Promise.resolve(writing).catch(function(){if(!legacyCopy(url))throw new Error('Copy failed');}).then(function(){
                say('这条留言的链接已复制');
            }).catch(function(){manualCopy(button,url);}).finally(function(){delete button.dataset.copying;});
        });
    }
    return {buildLink:buildLink,buttonHtml:buttonHtml,init:init};
});
