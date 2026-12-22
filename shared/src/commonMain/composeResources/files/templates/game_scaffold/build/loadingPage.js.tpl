(function () {
    if (window.APP) return;

    try {
        if (window.self !== window.top || window.self !== window.parent) return;
        if (window.frameElement) return;
    } catch (e) {
        return;
    }

    try {
        if (window.loadingView) return;
        if (window.parent && window.parent !== window && window.parent.GameToHall) return;
    } catch (e) {
        return;
    }

    if (!document.querySelector('meta[name="viewport"]')) {
        var vp = document.createElement('meta');
        vp.name = 'viewport';
        vp.content = 'width=device-width,initial-scale=1.0,maximum-scale=1.0,user-scalable=no,viewport-fit=cover';
        document.head.appendChild(vp);
    }

    var style = document.createElement('style');
    style.textContent = `
.gm-loading{position:fixed;top:0;right:0;bottom:0;left:0;z-index:99999;display:flex;flex-direction:column;justify-content:space-between;align-items:center;padding-bottom:calc(env(safe-area-inset-bottom,0px) + 6vh);background-color:#1e1f2d;color:#ffffff;font-family:'Inter',-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;overflow:hidden;-webkit-font-smoothing:antialiased;}
.gm-loading .center-content{margin:auto 0;display:flex;flex-direction:column;align-items:center;justify-content:center;text-align:center;}
.gm-loading .brand-title{font-size:1.6rem;font-weight:800;letter-spacing:1.2px;margin-bottom:1.4rem;color:#ffffff;}
.gm-loading .progress-text{font-size:1.15rem;font-weight:700;color:#ffffff;letter-spacing:0.5px;}
.gm-loading .mini-progress-track{width:80px;height:3px;background:rgba(255,255,255,0.12);border-radius:2px;margin-top:0.8rem;overflow:hidden;}
.gm-loading .mini-progress-fill{width:0%;height:100%;background:#ffffff;border-radius:2px;box-shadow:0 0 8px rgba(255,255,255,0.8);transition:width 0.08s linear;}
.gm-loading .footer-notice{font-size:0.82rem;font-weight:500;color:#e2e8f0;letter-spacing:0.2px;text-align:center;opacity:0.9;}
.gm-loading.gm-fading{opacity:0;transition:opacity 0.4s ease;}
.gm-modal-overlay{position:fixed;top:0;right:0;bottom:0;left:0;z-index:100000;background:rgba(0,0,0,0.7);display:flex;align-items:center;justify-content:center;}
.gm-modal-card{background:#1e1f2d;border-radius:12px;padding:28px 24px;max-width:320px;width:80%;text-align:center;box-shadow:0 8px 32px rgba(0,0,0,0.5);}
.gm-modal-msg{color:#ffffff;font-size:0.95rem;line-height:1.5;margin-bottom:20px;}
.gm-modal-btn{background:#ffffff;color:#1e1f2d;border:none;border-radius:8px;padding:10px 32px;font-size:0.95rem;font-weight:700;cursor:pointer;}
`;
    document.head.appendChild(style);

    var overlay = document.createElement('div');
    overlay.className = 'gm-loading';
    overlay.innerHTML = `
<div class="center-content">
  <div class="brand-title">{{PROJECT_NAME}}</div>
  <div class="progress-text">0%</div>
  <div class="mini-progress-track"><div class="mini-progress-fill"></div></div>
</div>
<div class="footer-notice">Loading game resources...</div>
`;
    document.body.appendChild(overlay);

    var progressEl = overlay.querySelector('.progress-text');
    var miniFill = overlay.querySelector('.mini-progress-fill');
    var completed = false;
    var hideTimer = null;

    function hide() {
        overlay.classList.add('gm-fading');
        setTimeout(function () {
            if (overlay.parentNode) overlay.parentNode.removeChild(overlay);
        }, 400);
    }

    var modalBlocking = false;
    var pendingGameClose = null;

    function doClose() {
        try { window.close(); } catch (err) {}
        setTimeout(function () {
            try { window.history.back(); } catch (err) {}
        }, 200);
    }

    window.APP = {
        progress: function (v) {
            v = Math.max(0, Math.min(100, Number(v) || 0));
            if (progressEl) progressEl.textContent = v + '%';
            if (miniFill) miniFill.style.width = v + '%';
        },
        gameOnload: function () {
            if (!completed) {
                completed = true;
                if (hideTimer) clearTimeout(hideTimer);
                hideTimer = setTimeout(hide, 500);
            }
        },
        openModal: function (msg) {
            modalBlocking = true;
            var modal = document.createElement('div');
            modal.className = 'gm-modal-overlay';
            modal.innerHTML = '<div class="gm-modal-card"><div class="gm-modal-msg"></div><button class="gm-modal-btn">Close</button></div>';
            modal.querySelector('.gm-modal-msg').textContent = msg || 'Load Error';
            modal.querySelector('.gm-modal-btn').onclick = function () {
                if (modal.parentNode) modal.parentNode.removeChild(modal);
                modalBlocking = false;
                if (pendingGameClose) {
                    var fn = pendingGameClose;
                    pendingGameClose = null;
                    fn();
                }
            };
            document.body.appendChild(modal);
            return true;
        },
        alert: function (t) {
            window.APP.openModal(t);
            return true;
        },
        getSafeAreaTop: function () {
            return 0;
        },
        gameClose: function () {
            if (modalBlocking) {
                pendingGameClose = doClose;
                return true;
            }
            doClose();
            return true;
        },
        openPage: function () {
            window.APP.openModal('Login required');
            return true;
        }
    };
})();
