(function () {
    'use strict';

    const viewer = document.getElementById('feedback-image-viewer');
    const image = viewer.querySelector('img');
    const spinner = viewer.querySelector('.miniapp-feedback-viewer-spinner');
    const error = viewer.querySelector('.miniapp-feedback-viewer-error');

    document.addEventListener('click', function (event) {
        const link = event.target.closest('[data-feedback-preview]');
        if (!link || !viewer.showModal || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
        event.preventDefault();
        spinner.hidden = false;
        error.hidden = true;
        image.hidden = true;
        viewer.showModal();
        image.src = link.href;
    });
    image.addEventListener('load', function () {
        spinner.hidden = true;
        image.hidden = false;
    });
    image.addEventListener('error', function () {
        spinner.hidden = true;
        image.hidden = true;
        error.hidden = false;
    });
    viewer.querySelector('button').addEventListener('click', function () { viewer.close(); });
    viewer.addEventListener('click', function (event) {
        if (event.target === viewer) viewer.close();
    });
    viewer.addEventListener('close', function () { image.removeAttribute('src'); });

    // Keep the original file input as the source of the multipart submission.
    document.querySelectorAll('.miniapp-reply-form').forEach(function (form) {
        const files = form.querySelector('input[type=file]');
        const previews = form.querySelector('[data-feedback-files]');
        let urls = [];
        files.addEventListener('change', function () {
            urls.forEach(function (url) { URL.revokeObjectURL(url); });
            urls = [];
            previews.textContent = '';
            Array.from(files.files).slice(0, 3).forEach(function (file, index) {
                const url = URL.createObjectURL(file);
                urls.push(url);
                const link = document.createElement('a');
                link.className = 'miniapp-feedback-photo';
                link.dataset.feedbackPreview = '';
                link.href = url;
                link.target = '_blank';
                link.rel = 'noopener';
                link.setAttribute('aria-label', '预览图片 ' + (index + 1));
                const thumb = document.createElement('img');
                thumb.alt = '';
                thumb.src = url;
                link.append(thumb);
                previews.append(link);
            });
            previews.hidden = urls.length === 0;
        });
    });

    document.addEventListener('error', function (event) {
        if (event.target.matches && event.target.matches('.miniapp-feedback-photo img')) event.target.hidden = true;
    }, true);
}());
