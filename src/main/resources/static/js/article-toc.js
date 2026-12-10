/* 文章目录：按正文标题生成目录、滚动时高亮当前标题、点目录平滑定位。
   （2026-10-09 前叫 extracted/pinghsu-post-1.js，从云笺模板的内联脚本抽出来的） */
(function () {
        let tocScrollLockUntil = 0;
        function ensureHeadingId(heading, index, usedIds) {
            const baseId = heading.id || 'article-heading-' + (index + 1);
            let id = baseId;
            let suffix = 2;

            while (usedIds.has(id)) {
                id = baseId + '-' + suffix;
                suffix += 1;
            }

            heading.id = id;
            usedIds.add(id);
            return id;
        }

        function bindTocDisclosure(toc, article, hasHeadings) {
            const grid = toc.closest('[data-toc-preference]');
            const button = grid && grid.querySelector('.ff-toc-toggle');
            if (!button) return;
            const key = grid.dataset.tocPreference;
            const name = hasHeadings ? '文章目录' : '阅读进度';
            if (!hasHeadings) button.querySelector('.ff-toc-tab-label').textContent = '进度';

            function setExpanded(open) {
                const label = (open ? '收起' : '展开') + name;
                grid.classList.toggle('has-open-toc', open);
                button.setAttribute('aria-expanded', String(open));
                button.setAttribute('aria-label', label);
                button.title = label;
                toc.toggleAttribute('inert', !open);
                toc.setAttribute('aria-hidden', String(!open));
            }
            function restore() {
                try { setExpanded(localStorage.getItem(key) === 'true'); }
                catch (ignored) { setExpanded(grid.classList.contains('has-open-toc')); }
            }
            function choose(open) {
                // Reflow the article once; keep the visible paragraph in place when its lines rewrap.
                let anchor = null;
                if (window.innerWidth >= 1024) {
                    const rect = article.getBoundingClientRect();
                    const hit = document.elementFromPoint(rect.left + rect.width / 2, Math.min(135, window.innerHeight / 3));
                    if (hit && article.contains(hit)) anchor = hit.closest('p,li,pre,tr,figure,h1,h2,h3,h4,h5');
                }
                const oldTop = anchor && anchor.getBoundingClientRect().top;
                setExpanded(open);
                if (anchor) window.scrollBy({top: anchor.getBoundingClientRect().top - oldTop, behavior: 'instant'});
                try { localStorage.setItem(key, String(open)); } catch (ignored) {}
            }
            restore();
            button.addEventListener('click', function () {
                grid.classList.add('toc-interactive');
                choose(!grid.classList.contains('has-open-toc'));
            });
            button.parentElement.addEventListener('keydown', function (event) {
                if (event.key === 'Escape' && grid.classList.contains('has-open-toc')) {
                    event.preventDefault();
                    button.focus({preventScroll: true});
                    choose(false);
                }
            });
            window.addEventListener('storage', function (event) {
                if (event.key === key || event.key === null) restore();
            });
            window.addEventListener('pageshow', function (event) {
                if (event.persisted) restore();
            });
        }

        function buildArticleToc() {
            const tocWrap = document.getElementById('post-toc-left');
            const tocList = document.getElementById('post-toc-list');
            const tocLabel = document.getElementById('post-toc-label');
            const articleContent = document.getElementById('article-content');
            if (!tocWrap || !tocList || !articleContent) return;

            const headings = Array.prototype.slice.call(
                articleContent.querySelectorAll('h1, h2, h3, h4, h5')
            ).filter(function (heading) {
                return heading.textContent && heading.textContent.trim().length > 0;
            });

            bindTocDisclosure(tocWrap, articleContent, headings.length > 0);
            if (!headings.length) {
                tocWrap.classList.add('is-empty');
                tocWrap.setAttribute('aria-label', '阅读进度');
                tocList.innerHTML = '';
                if (tocLabel) tocLabel.textContent = '阅读进度';
                return;
            }

            tocWrap.classList.remove('is-empty');
            tocWrap.setAttribute('aria-label', '文章目录');
            if (tocLabel) tocLabel.textContent = '文章目录';

            const linksByHeading = new Map();
            let activeLink = null;
            function activate(link) {
                if (!link || link === activeLink) return;
                if (activeLink) activeLink.classList.remove('is-active');
                link.classList.add('is-active');
                activeLink = link;
            }

            const fragment = document.createDocumentFragment();
            const usedHeadingIds = new Set();
            headings.forEach(function (heading, index) {
                const id = ensureHeadingId(heading, index, usedHeadingIds);
                const level = parseInt(heading.tagName.replace('H', ''), 10);
                const item = document.createElement('li');
                const link = document.createElement('a');

                item.className = 'post-toc-item post-toc-level-' + level;
                link.className = 'post-toc-link';
                link.href = '#' + id;
                link.textContent = heading.textContent.trim();
                link.title = link.textContent;
                linksByHeading.set(heading, link);
                link.addEventListener('click', function (event) {
                    event.preventDefault();
                    if (event.detail > 0 && event.currentTarget) {
                        event.currentTarget.blur();
                    }
                    tocScrollLockUntil = Date.now() + 1600;
                    activate(link);
                    heading.scrollIntoView({behavior: 'smooth', block: 'start'});
                    if (window.history && window.history.replaceState) {
                        window.history.replaceState(null, '', '#' + id);
                    }
                    window.setTimeout(function () {
                        tocScrollLockUntil = 0;
                    }, 1700);
                });

                item.appendChild(link);
                fragment.appendChild(item);
            });

            tocList.innerHTML = '';
            tocList.appendChild(fragment);

            activate(linksByHeading.get(headings[0]));
            if ('IntersectionObserver' in window) {
                const headingObserver = new IntersectionObserver(function (entries) {
                    if (Date.now() < tocScrollLockUntil) return;
                    const visibleHeadings = entries
                        .filter(function (entry) {
                            return entry.isIntersecting;
                        })
                        .sort(function (left, right) {
                            return left.boundingClientRect.top - right.boundingClientRect.top;
                        });
                    if (visibleHeadings.length) {
                        activate(linksByHeading.get(visibleHeadings[0].target));
                    }
                }, {
                    rootMargin: '-108px 0px -68% 0px',
                    threshold: 0
                });
                headings.forEach(function (heading) {
                    headingObserver.observe(heading);
                });
            }
        }

        document.addEventListener('DOMContentLoaded', buildArticleToc);
    })();
