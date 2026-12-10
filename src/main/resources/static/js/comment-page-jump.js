/* Delegation also covers the guestbook fragment replaced after a comment is published. */
(function () {
    function jump(control) {
        var input = control.querySelector('.page-jump-input');
        input.required = true;
        if (!input.reportValidity()) return;
        var page = input.valueAsNumber;
        var pager = control.closest('.el-pagination');
        var current = control.dataset.current || pager.querySelector('.item.active').textContent;
        if (page === Number(current)) {
            var target = control.closest('#comment-container') || document.documentElement;
            target.scrollIntoView({block: 'start', behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth'});
            input.value = '';
            return;
        }
        if (control.dataset.prefix) {
            window.location.assign(control.dataset.prefix + page + (control.dataset.suffix || ''));
        } else {
            // The original guestbook template uses a button row without a form.
            window.location.assign('/links?page=' + page + '#comment-container');
        }
    }
    document.addEventListener('submit', function (event) {
        if (!event.target.matches('form.page-jump')) return;
        event.preventDefault();
        jump(event.target);
    });
    document.addEventListener('click', function (event) {
        var button = event.target.closest('.page-jump:not(form) .page-jump-btn');
        if (button) jump(button.closest('.page-jump'));
    });
    document.addEventListener('keydown', function (event) {
        if (event.key === 'Enter' && event.target.matches('.page-jump:not(form) .page-jump-input')) {
            event.preventDefault();
            jump(event.target.closest('.page-jump'));
        }
    });
})();
