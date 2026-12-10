/* Login feedback and arithmetic check. Destination validation remains on the server. */
let currentCorrectAnswer;
    let loginSubmitting = false;
    const $loginBtn = $("#btn_login");

    $(document).ready(function () {
        $loginBtn.click(showVerifyModal);
        $('.login-form').on('submit', function (event) { event.preventDefault(); showVerifyModal(); });
        if (!window.matchMedia('(max-width: 1199px)').matches) {
            $('#userName').trigger('focus');
        }

        $('#cancelVerify').on('click', closeVerifyModal);
        $('#verifyModal').on('click', function (event) {
            if (event.target === this) {
                closeVerifyModal();
            }
        });
        $(document).on('keydown', function (event) {
            if (event.key === 'Escape' && $('#verifyModal').hasClass('is-visible')) {
                event.preventDefault();
                closeVerifyModal();
            }
        });

        // 密码框回车触发登录验证
        $("#userPwd").keyup(function (event) {
            if (event.key === "Enter") {
                showVerifyModal();
            }
        });

        // 算术输入框回车触发验证
        $("#verifyInput").keyup(function (event) {
            if (event.key === "Enter") {
                verifyAnswer();
            }
        });
    });

    function showVerifyModal() {
        if (loginSubmitting) return;
        if (!$("#userName").val().trim() || !$("#userPwd").val()) {
            showToast("请输入用户名和密码", "error", 2000); return;
        }
        const operation = Math.floor(Math.random() * 3);
        let num1, num2, operator;

        switch (operation) {
            case 0:
                num1 = Math.floor(Math.random() * 10) + 1;
                num2 = Math.floor(Math.random() * 10) + 1;
                currentCorrectAnswer = num1 + num2;
                operator = '+';
                break;
            case 1:
                num1 = Math.floor(Math.random() * 20) + 10;
                num2 = Math.floor(Math.random() * 10) + 1;
                currentCorrectAnswer = num1 - num2;
                operator = '-';
                break;
            case 2:
                num1 = Math.floor(Math.random() * 5) + 1;
                num2 = Math.floor(Math.random() * 5) + 1;
                currentCorrectAnswer = num1 * num2;
                operator = '×';
                break;
        }

        $("#verifyQuestion").text(`人机验证：${num1} ${operator} ${num2} = ？`);
        $("#verifyModal").addClass("is-visible").attr("aria-hidden", "false");
        $("#verifyInput").val('').focus();
    }

    function closeVerifyModal() {
        $('#verifyModal').removeClass('is-visible').attr('aria-hidden', 'true');
        $loginBtn.trigger('focus');
    }

    function verifyAnswer() {
        const userInput = $("#verifyInput").val().trim();
        const $modal = $("#verifyModal");

        if (!userInput) {
            showToast("请输入计算结果", "info", 2000);
            return;
        }

        const userAnswer = parseInt(userInput, 10);
        if (isNaN(userAnswer)) {
            showToast("请输入有效的数字", "error", 3000);
            return;
        }

        if (userAnswer !== currentCorrectAnswer) {
            showToast(`计算错误！正确答案是：${currentCorrectAnswer}`, "error", 3000);
            showVerifyModal();
            return;
        }

        $modal.removeClass("is-visible").attr("aria-hidden", "true");
        executeLogin();
    }

    function executeLogin() {
        if (loginSubmitting) return;
        const userName = $("#userName").val().trim();
        const userPwd = $("#userPwd").val();

        if (!userName) {
            showToast("请输入用户名", "error", 3000);
            return;
        }
        if (!userPwd) {
            showToast("请输入密码", "error", 3000);
            return;
        }

        loginSubmitting = true;
        $("#adminAuthStatus").text("正在登录…");
        loadingText($loginBtn, "登录中...");

        $.ajax({
            type: "POST",
            url: "/admin/getLogin",
            dataType: "json",
            timeout: 20000,
            data: {userName, userPwd, returnTo: loginReturnTarget()},
            success: function (res) {
                if (res.flag) {
                    $("#adminAuthStatus").text("登录成功，正在返回…");
                    if (window.AdminSession) window.AdminSession.loginComplete(res.data && res.data.redirectUrl);
                    else window.location.reload(); // The authenticated GET also resolves the safe server-side target.
                } else {
                    showToast(res.msg || "登录失败，请检查账号密码", "error", 3000);
                    resetLogin();
                }
            },
            error: function (xhr) {
                const errorMsg = (xhr.responseJSON && xhr.responseJSON.msg) || "服务器异常，请稍后再试";
                showToast(errorMsg, "error", 3000);
                resetLogin();
            }
        });
    }

    function loginReturnTarget() {
        const target = document.getElementById('adminReturnTo').value || '/admin/index';
        // HTTP redirects cannot send a fragment to the server; retain an inherited anchor.
        return target.indexOf('#') < 0 ? target + window.location.hash : target;
    }

    function resetLogin() {
        loginSubmitting = false;
        $("#adminAuthStatus").text('');
        loadingBack($loginBtn, "登录工作台");
    }

    function showToast(text, type, duration, callback) {
        if (typeof $.toast !== 'undefined') {
            $.toast({
                text: text,
                heading: false,
                icon: type,
                showHideTransition: 'fade',
                allowToastClose: true,
                hideAfter: duration,
                stack: 1,
                position: 'top-center',
                loader: true,
                loaderBg: '#ffffff',
                afterHidden: callback
            });
        } else {
            alert(`${type.toUpperCase()}: ${text}`);
            if (callback) callback();
        }
    }

    function loadingText(btn, text) {
        $(btn).text(text).prop('disabled', true);
    }

    function loadingBack(btn, text) {
        $(btn).text(text).prop('disabled', false);
    }
