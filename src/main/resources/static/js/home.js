/* 首页：天气卡片展开、文章卡片整卡可点、封面加载失败兜底、「正在做」项目列表展开。
   （2026-10-09 前叫 extracted/pinghsu-index-1.js，从云笺模板的内联脚本抽出来的） */
(function () {
        var weatherCard = document.querySelector('.home-widget-weather');
        var weatherDetail = document.getElementById('home-weather-detail');
        if (weatherCard && weatherDetail && !weatherCard.airWeatherInitialized) {
            // InstantClick restores cached DOM nodes and executes inline scripts again.
            weatherCard.airWeatherInitialized = true;
            var weatherHover = window.matchMedia('(hover: hover) and (pointer: fine)');
            function setWeatherExpanded(expanded) {
                weatherCard.classList.toggle('is-expanded', expanded);
                weatherCard.setAttribute('aria-expanded', String(expanded));
                // 卡片内容会被 blog-weather.js 整体换成真实天气，明细节点每次重新找
                var detail = document.getElementById('home-weather-detail');
                if (detail) detail.setAttribute('aria-hidden', String(!expanded));
            }
            document.addEventListener('blog:weather-loaded', function () {
                setWeatherExpanded(weatherCard.getAttribute('aria-expanded') === 'true');
            });
            function toggleWeather() {
                setWeatherExpanded(weatherCard.getAttribute('aria-expanded') !== 'true');
            }
            weatherCard.addEventListener('click', toggleWeather);
            weatherCard.addEventListener('keydown', function (event) {
                if (event.key === 'Enter' || event.key === ' ') {
                    event.preventDefault();
                    if (!event.repeat) toggleWeather();
                } else if (event.key === 'Escape') {
                    setWeatherExpanded(false);
                }
            });
            weatherCard.addEventListener('pointerenter', function (event) {
                if (weatherHover.matches && event.pointerType === 'mouse') setWeatherExpanded(true);
            });
            weatherCard.addEventListener('pointerleave', function (event) {
                if (event.pointerType === 'mouse' && !weatherCard.matches(':focus-visible')) {
                    setWeatherExpanded(false);
                }
            });
            weatherCard.addEventListener('focus', function () {
                if (weatherCard.matches(':focus-visible')) setWeatherExpanded(true);
            });
            weatherCard.addEventListener('blur', function () { setWeatherExpanded(false); });
            document.body.addEventListener('pointerdown', function (event) {
                if (!weatherCard.contains(event.target)) setWeatherExpanded(false);
            });
        }

        document.querySelectorAll('.home-post-thumbnail img').forEach(function (image) {
            image.addEventListener('error', function () {
                var thumbnail = image.closest('.home-post-thumbnail');
                var card = image.closest('.home-post-card');
                if (thumbnail) {
                    thumbnail.hidden = true;
                }
                if (card) {
                    var atmosphere = card.querySelector('.home-post-atmosphere');
                    if (atmosphere) {
                        atmosphere.hidden = true;
                    }
                    card.classList.add('home-post-card-no-thumbnail');
                }
            }, {once: true});
        });

        document.querySelectorAll('.air-post-card[data-href]').forEach(function (card) {
            function goToArticle(event) {
                if (event && event.target.closest('a, button, input, textarea, select, label')) {
                    return;
                }
                var href = card.getAttribute('data-href');
                if (href) {
                    window.location.href = href;
                }
            }

            card.addEventListener('click', goToArticle);
            card.addEventListener('keydown', function (event) {
                if (event.key === 'Enter' || event.key === ' ') {
                    event.preventDefault();
                    goToArticle(event);
                }
            });
        });

        var projectCard = document.querySelector('.home-project-card');
        var projectExtra = document.getElementById('home-project-extra');
        var projectToggle = document.getElementById('home-project-toggle');
        var projectToggleLabel = document.getElementById('home-project-toggle-label');
        var projectExtraLinks = projectExtra ? projectExtra.querySelectorAll('a') : [];

        function setProjectExpanded(expanded) {
            if (!projectCard || !projectExtra || !projectToggle || !projectToggleLabel) return;

            projectCard.classList.toggle('is-expanded', expanded);
            projectToggle.setAttribute('aria-expanded', expanded ? 'true' : 'false');
            projectExtra.setAttribute('aria-hidden', expanded ? 'false' : 'true');
            projectToggleLabel.textContent = expanded ? '收起项目' : '查看全部';

            projectExtraLinks.forEach(function (link) {
                if (expanded) {
                    link.removeAttribute('tabindex');
                } else {
                    link.setAttribute('tabindex', '-1');
                }
            });

        }

        if (projectToggle) {
            projectToggle.addEventListener('click', function () {
                setProjectExpanded(projectToggle.getAttribute('aria-expanded') !== 'true');
            });
            setProjectExpanded(false);
        }

    })();
