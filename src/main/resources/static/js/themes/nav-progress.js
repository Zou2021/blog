// Shared progress UI observes the single navigation coordinator; it never intercepts links.
(function(){
    var bar;
    document.addEventListener('blog:navigation-start',function(){
        if(!bar){bar=document.createElement('div');bar.className='nav-progress';bar.setAttribute('aria-hidden','true');document.body.appendChild(bar);}
        bar.classList.remove('is-active');void bar.offsetWidth;bar.classList.add('is-active');
    });
    document.addEventListener('blog:navigation-end',function(){if(bar)bar.classList.remove('is-active');});
    window.addEventListener('pageshow',function(){if(bar)bar.classList.remove('is-active');});
})();
