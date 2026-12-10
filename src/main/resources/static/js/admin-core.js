/* Shared admin behavior. CSRF values are supplied by the rendered page. */
function isUnsafeMethod(method) {
    return !/^(GET|HEAD|OPTIONS|TRACE)$/i.test(method || 'GET');
}

function submitCsrfPost(url, params) {
    var form = document.createElement('form');
    form.method = 'post';
    form.action = url;
    var values = params || {};
    values[window.blogCsrfParam] = window.blogCsrfToken;
    Object.keys(values).forEach(function (name) {
        var input = document.createElement('input');
        input.type = 'hidden';
        input.name = name;
        input.value = values[name];
        form.appendChild(input);
    });
    document.body.appendChild(form);
    form.submit();
}

function adminInlineAttachmentOptions() {
    var headers = {};
    if (window.blogCsrfToken) {
        headers[window.blogCsrfHeader] = window.blogCsrfToken;
    }
    return {
        uploadUrl: '/admin/attachment/upload',
        jsonFieldName: 'data',
        extraHeaders: headers,
        allowedTypes: ['image/jpeg', 'image/png', 'image/jpg', 'image/gif', 'image/webp', 'image/bmp']
    };
}

$(function () {
    $('form[method="post"], form[method="POST"]').each(function () {
        if (!$(this).find('input[name="' + window.blogCsrfParam + '"]').length) {
            $('<input>').attr({type: 'hidden', name: window.blogCsrfParam, value: window.blogCsrfToken}).appendTo(this);
        }
    });
    $.ajaxSetup({
        beforeSend: function (xhr, settings) {
            if (window.blogCsrfToken && isUnsafeMethod(settings.type)) {
                xhr.setRequestHeader(window.blogCsrfHeader, window.blogCsrfToken);
            }
        }
    });

    var currentPath = window.location.pathname.replace(/\/$/, '') || '/';
    var $menuLinks = $('.app-menu a[href]').filter(function () {
        var href = (this.getAttribute('href') || '').split('?')[0].replace(/\/$/, '');
        return href && href !== '#' && href !== 'javascript:void(0)';
    });
    var $activeLink = $menuLinks.filter(function () {
        var href = (this.getAttribute('href') || '').split('?')[0].replace(/\/$/, '');
        if (href === '/admin') {
            return currentPath === '/admin' || currentPath === '/admin/index';
        }
        return currentPath === href || currentPath.indexOf(href + '/') === 0;
    }).sort(function (a, b) {
        return (b.getAttribute('href') || '').length - (a.getAttribute('href') || '').length;
    }).first();

    if ($activeLink.length) {
        $activeLink.addClass('active').attr('aria-current', 'page');
        var $tree = $activeLink.closest('.treeview');
        if ($tree.length) {
            $tree.addClass('is-expanded');
            $tree.children('[data-toggle="treeview"]').addClass('active').attr('aria-expanded', 'true');
        }
    }

    var sidebarWasMobile = window.matchMedia('(max-width: 1199px)').matches;
    var sidebarScrollLock = null;

    function focusSidebarControl(element) {
        if (!element) return;
        if (window.PageScrollStability) {
            window.PageScrollStability.focusWithoutScrolling(
                element,
                window.PageScrollStability.capture());
        } else {
            $(element).trigger('focus');
        }
    }

    function syncSidebarState() {
        var isMobile = window.matchMedia('(max-width: 1199px)').matches;
        var isToggled = $('body').hasClass('sidenav-toggled');
        var isExpanded = isMobile ? isToggled : !isToggled;
        $('.app-sidebar__toggle')
            .attr('aria-expanded', isExpanded ? 'true' : 'false')
            .attr('aria-label', isMobile
                ? (isExpanded ? '关闭导航菜单' : '打开导航菜单')
                : (isExpanded ? '收起侧边栏' : '展开侧边栏'));
        $('.admin-tabbar__menu').attr('aria-expanded', isMobile && isExpanded ? 'true' : 'false');
        $('.app-sidebar').attr('aria-hidden', !isExpanded ? 'true' : 'false').prop('inert', !isExpanded);
        $('.app-sidebar__overlay').attr('aria-hidden', isMobile && isExpanded ? 'false' : 'true');
        $('body').toggleClass('admin-sidebar-open', isMobile && isExpanded);
        if (isMobile && isExpanded && !sidebarScrollLock
            && window.PageScrollStability) {
            sidebarScrollLock = window.PageScrollStability.acquire(
                'admin-sidebar');
        } else if ((!isMobile || !isExpanded) && sidebarScrollLock
            && window.PageScrollStability) {
            window.PageScrollStability.release(sidebarScrollLock);
            sidebarScrollLock = null;
        }
    }

    window.AdminShell = {
        closeSidebar: function () {
            if (window.matchMedia('(max-width: 1199px)').matches) {
                $('body').removeClass('sidenav-toggled');
                syncSidebarState();
            }
        }
    };

    // 窄屏打开菜单的是底部导航的「菜单」，关掉后焦点还给它
    function sidebarTrigger() {
        return window.matchMedia('(max-width: 1199px)').matches
            ? $('.admin-tabbar__menu:visible')[0] : $('.app-sidebar__toggle')[0];
    }

    $('.app-sidebar__toggle, .admin-tabbar__menu').on('click', function () {
        window.setTimeout(function () {
            syncSidebarState();
            if (window.matchMedia('(max-width: 1199px)').matches
                && $('body').hasClass('sidenav-toggled')) {
                var $focusTarget = $('.app-menu a.active').first();
                focusSidebarControl(
                    ($focusTarget.length
                        ? $focusTarget
                        : $('.app-menu a').first())[0]);
            }
        }, 0);
    });

    $('.app-sidebar__overlay').on('click', function () {
        window.setTimeout(function () {
            syncSidebarState();
            focusSidebarControl(sidebarTrigger());
        }, 0);
    });

    $('.treeview > [data-toggle="treeview"]').each(function () {
        var expanded = $(this).parent().hasClass('is-expanded');
        $(this).attr('aria-expanded', expanded ? 'true' : 'false');
        $(this).siblings('.treeview-menu').attr('aria-hidden', expanded ? 'false' : 'true').prop('inert', !expanded);
    }).on('click', function () {
        var trigger = this;
        window.setTimeout(function () {
            var expanded = $(trigger).parent().hasClass('is-expanded');
            $(trigger).attr('aria-expanded', expanded ? 'true' : 'false');
            $(trigger).siblings('.treeview-menu').attr('aria-hidden', expanded ? 'false' : 'true').prop('inert', !expanded);
        }, 0);
    });

    $('.app-menu a[href]').on('click', function () {
        if (window.matchMedia('(max-width: 1199px)').matches && this.getAttribute('href') !== '#') {
            $('body').removeClass('sidenav-toggled');
            syncSidebarState();
        }
    });

    $(document).on('keydown', function (event) {
        if (event.key === 'Tab' && window.matchMedia('(max-width: 1199px)').matches
            && $('body').hasClass('sidenav-toggled')) {
            var controls = $('.app-sidebar a:visible, .app-sidebar button:visible').toArray();
            var first = controls[0], last = controls[controls.length - 1];
            if (event.shiftKey && (document.activeElement === first || !$('.app-sidebar')[0].contains(document.activeElement))) {
                event.preventDefault(); focusSidebarControl(last);
            } else if (!event.shiftKey && document.activeElement === last) {
                event.preventDefault(); focusSidebarControl(first);
            }
        }
        if (event.key === 'Escape' && window.matchMedia('(max-width: 1199px)').matches
            && $('body').hasClass('sidenav-toggled')) {
            $('body').removeClass('sidenav-toggled');
            syncSidebarState();
            focusSidebarControl(sidebarTrigger());
        }
    });

    // 底部导航当前项：取路径最长的那个匹配，「写文章」比「文章」优先
    var $tab = $('.admin-tabbar__item[data-match]').filter(function () {
        var match = this.getAttribute('data-match');
        return match === '/admin'
            ? (currentPath === '/admin' || currentPath === '/admin/index')
            : (currentPath === match || currentPath.indexOf(match + '/') === 0);
    }).sort(function (a, b) {
        return b.getAttribute('data-match').length - a.getAttribute('data-match').length;
    }).first();
    $tab.addClass('active').attr('aria-current', 'page');

    // 列表筛选框：<input data-filter-target="#表格id" data-filter-empty="没有匹配时的提示">，按行文字即时过滤（标签、分类等不分页的长列表）
    $('[data-filter-target]').each(function () {
        var input = this;
        var table = document.querySelector(input.getAttribute('data-filter-target'));
        if (!table) return;
        var emptyRow = null;
        $(input).on('input', function () {
            var query = input.value.trim().toLowerCase();
            var shown = 0;
            $(table).find('tbody tr').not('.admin-table-head, .admin-filter-empty').each(function () {
                var match = !query || this.textContent.toLowerCase().indexOf(query) !== -1;
                this.hidden = !match;
                if (match) shown++;
            });
            if (!emptyRow) {
                var cols = $(table).find('tr').first().children().length || 1;
                emptyRow = $('<tr class="admin-filter-empty"><td></td></tr>').find('td')
                    .attr('colspan', cols).text(input.getAttribute('data-filter-empty') || '没有匹配的内容').end()[0];
                $(table).find('tbody').append(emptyRow);
            }
            emptyRow.hidden = shown > 0;
        });
    });

    // 手机上输入时键盘弹起，底部导航会顶在键盘上面挡住输入框：聚焦输入控件时先收起来
    function isTypingTarget(el) {
        if (!el || !el.tagName) return false;
        if (el.isContentEditable) return true;
        if (el.tagName === 'TEXTAREA' || el.tagName === 'SELECT') return true;
        return el.tagName === 'INPUT'
            && !/^(button|submit|reset|checkbox|radio|file|range|color|hidden|image)$/i.test(el.type || 'text');
    }
    $(document).on('focusin', function (event) {
        if (isTypingTarget(event.target)) $('body').addClass('admin-typing');
    }).on('focusout', function () {
        window.setTimeout(function () {
            if (!isTypingTarget(document.activeElement)) $('body').removeClass('admin-typing');
        }, 60);
    });

    $('.app-content table.table').not('[data-responsive="off"]').each(function () {
        var $table = $(this);
        var $firstRow = $table.find('tr').first();
        var headers = $firstRow.children('th, td').map(function () {
            return $(this).text().replace(/\s+/g, ' ').trim();
        }).get();

        if (headers.length < 2) {
            return;
        }

        $table.addClass('admin-responsive-table');
        if (!$table.parent().hasClass('table-responsive')) {
            $table.wrap('<div class="table-responsive admin-table-scroll" tabindex="0" role="region"></div>');
        }
        var tableLabel = $table.closest('.tile').find('.tile-title').first().text().trim() || '数据表格';
        $table.parent('.table-responsive').attr({
            tabindex: '0',
            role: 'region',
            'aria-label': tableLabel
        });
        if (!$table.children('thead').length) {
            $firstRow.addClass('admin-table-head');
        }

        $table.find('tr').not($firstRow).each(function () {
            $(this).children('th, td').each(function (index) {
                if (!this.hasAttribute('colspan') && headers[index]) {
                    this.setAttribute('data-label', headers[index]);
                    if (!$(this).children('.admin-cell-value').length) {
                        $(this).wrapInner('<div class="admin-cell-value"></div>');
                    }
                }
            });
        });
    });

    syncSidebarState();
    $(window).on('resize', function () {
        var isMobile = window.matchMedia('(max-width: 1199px)').matches;
        if (isMobile !== sidebarWasMobile) {
            $('body').removeClass('sidenav-toggled');
            sidebarWasMobile = isMobile;
        }
        syncSidebarState();
    });
});
