async function managedFetch(path, options) {
    const url = new URL(path, location.origin);
    if (url.origin !== location.origin || !/^\/admin\/(chat|zjh)\/api\//.test(url.pathname)) throw new Error('无效的管理地址');
    const request = {...options, headers: new Headers(options && options.headers), credentials: 'same-origin'};
    request.headers.set('Accept', 'application/json');
    if (!['GET', 'HEAD'].includes((request.method || 'GET').toUpperCase())) {
        request.headers.set(window.blogCsrfHeader, window.blogCsrfToken);
    }
    return fetch(url, request);
}
