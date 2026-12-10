const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const resources = path.resolve(__dirname, '../../main/resources');
const source = fs.readFileSync(path.join(resources, 'static/js/comment-audit-core.js'), 'utf8');

function environment(extra = {}) {
    const tasks = [];
    const context = {document: {getElementById: () => null}, setTimeout: callback => tasks.push(callback), ...extra};
    context.window = context;
    vm.createContext(context);
    vm.runInContext(source, context);
    return {context, tasks};
}

test('delegates asynchronous comment lookup to the existing observer with its callback', () => {
    let received;
    const callback = () => {};
    const {context} = environment({CommentSubmitNavigation: {waitForComment: (...args) => { received = args; }}});
    context.waitForCommentElement(42, callback);
    assert.equal(received[0], 42);
    assert.equal(received[1], callback);
    assert.equal(typeof received[2].onTimeout, 'function');
});

test('callback argument cannot turn the fallback into an infinite retry loop', () => {
    let timeouts = 0;
    const {context, tasks} = environment({showErrorToast: () => timeouts++});
    context.ensureThreadRepliesVisible(null, 42);
    let steps = 0;
    while (tasks.length && steps++ < 30) tasks.shift()();
    assert.equal(tasks.length, 0);
    assert.equal(timeouts, 1);
    assert.ok(steps <= 20);
});

test('renders a delayed reply exactly once', () => {
    const {context, tasks} = environment();
    let found = 0;
    const element = {};
    context.waitForCommentElement(42, result => { assert.equal(result, element); found++; });
    context.document.getElementById = () => element;
    tasks.shift()();
    assert.equal(found, 1);
    assert.equal(tasks.length, 0);
});

for (const page of ['post', 'links']) {
    test(`${page} escapes reply metadata in text and attribute contexts`, () => {
        const {context} = environment({formatDate: () => '2026-09-05'});
        const template = fs.readFileSync(path.join(resources, `templates/themes/pinghsu/${page}.html`), 'utf8');
        const start = template.indexOf('    function renderReplyItem(reply)');
        const end = template.indexOf('    function formatDate(', start);
        vm.runInContext(template.slice(start, end), context);
        const payload = '\"><img src=x onerror=alert(1)>';
        const rendered = context.renderReplyItem({id: 42, nickname: payload, parentName: payload,
            avatar: payload, province: payload, content: 'safe'});
        assert.equal(rendered.includes(payload), false);
        assert.equal(rendered.includes('<img src=x'), false);
        assert.ok(rendered.includes('&quot;&gt;&lt;img'));
        assert.ok(template.includes('${escapeCommentHtml(commentNickname)}'));
        assert.ok(template.includes('${escapeCommentHtml(avatarSrc)}'));
    });
}
