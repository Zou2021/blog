(function () {
    const text = document.getElementById('friends-copy-text');
    const button = document.getElementById('friends-copy');
    const status = document.querySelector('.friends-copy-status');
    const form = document.querySelector('.friends-form');
    function validate(field) {
        const value = field.value.trim();
        let message = '';
        if (!value) {
            message = '此项必填，请输入有效内容。';
        } else if (field.type === 'url' && !validAddress(value)) {
            message = '请填写完整的 http 或 https 网址，例如 https://example.com。';
        }
        field.setCustomValidity(message);
    }
    function validAddress(value) {
        const match = /^https?:\/\/([^/?#]+)(?:[/?#]|$)/i.exec(value);
        if (!match || /[\s\\<>"{}`|^\u0000-\u001f\u007f]/u.test(value) || /%(?![\da-f]{2})/i.test(value)) return false;
        const authority = /^(\[[0-9a-f:.]+\]|[^:@%]+)(?::([0-9]+))?$/i.exec(match[1]);
        if (!authority || (authority[2] && Number(authority[2]) < 1)) return false;
        try {
            const url = new URL(value);
            if (url.hostname.startsWith('[')) return true;
            const labels = url.hostname.replace(/\.$/, '').split('.');
            // Browser URL parsers also accept shorthand numeric hosts. Require a complete address.
            if (/^[0-9.]+$/.test(url.hostname) && authority[1] !== url.hostname) return false;
            return labels.length >= 2 && labels.every(
                label => /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/i.test(label));
        } catch (_) { return false; }
    }
    if (form) {
        const fields = form.querySelectorAll('input[required], textarea[required]');
        fields.forEach(function (field) {
            validate(field);
            field.addEventListener('input', function () { validate(field); });
            field.addEventListener('change', function () { validate(field); });
        });
        // Recheck autofilled and restored values before invoking the native field prompts.
        form.noValidate = true;
        form.addEventListener('submit', function (event) {
            fields.forEach(validate);
            if (!form.reportValidity()) event.preventDefault();
        });
    }

    if (!text || !button || !status) return;
    let hideTimer;
    function notify(message) {
        window.clearTimeout(hideTimer);
        status.textContent = message;
        hideTimer = window.setTimeout(function () { status.textContent = ''; }, 2000);
    }
    button.hidden = false;
    button.addEventListener('click', async function () {
        try {
            await navigator.clipboard.writeText(text.textContent);
            notify('四项信息已复制');
        } catch (_) {
            const range = document.createRange();
            range.selectNodeContents(text);
            text.focus();
            const selection = window.getSelection();
            selection.removeAllRanges();
            selection.addRange(range);
            let copied = false;
            try { copied = document.execCommand('copy'); } catch (_) { /* Keep the selection for manual copy. */ }
            notify(copied ? '四项信息已复制' : '已选中四项信息，请使用系统复制');
        }
    });
}());
