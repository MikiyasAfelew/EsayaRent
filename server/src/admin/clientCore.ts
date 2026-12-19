export const adminClientCore = String.raw`  <script>
  (function () {
    "use strict";

    var API_KEY = __FIREBASE_API_KEY__;
    var STORAGE_KEY = "renteasy.admin.session";

    var state = {
      idToken: "",
      refreshToken: "",
      email: "",
      expiresAt: 0,
      section: "dashboard",
      statusFilter: "PENDING_REVIEW",
      propertyStatusFilter: "PENDING_REVIEW",
      userRoleFilter: "ALL",
      userStatusFilter: "ALL",
      userQuery: "",
      verifications: [],
      properties: [],
      users: [],
      messages: [],
      selectedUser: null,
      userStats: { total: 0, owners: 0, renters: 0, active: 0, disabled: 0 },
      pendingCounts: { verifications: 0, properties: 0 },
      loading: false,
      busyId: "",
      confirmAction: null
    };

    function $(id) { return document.getElementById(id); }

    function makeEl(tag, className, text) {
      var node = document.createElement(tag);
      if (className) node.className = className;
      if (text !== undefined && text !== null) node.textContent = String(text);
      return node;
    }

    function decodeJwtPayload(token) {
      try {
        var part = token.split(".")[1];
        if (!part) return null;
        var base64 = part.replace(/-/g, "+").replace(/_/g, "/");
        while (base64.length % 4) base64 += "=";
        return JSON.parse(atob(base64));
      } catch (err) {
        return null;
      }
    }

    function saveSession() {
      localStorage.setItem(STORAGE_KEY, JSON.stringify({
        idToken: state.idToken,
        refreshToken: state.refreshToken,
        email: state.email,
        expiresAt: state.expiresAt
      }));
    }

    function clearSession() {
      state.idToken = "";
      state.refreshToken = "";
      state.email = "";
      state.expiresAt = 0;
      localStorage.removeItem(STORAGE_KEY);
    }

    function restoreSession() {
      try {
        var raw = localStorage.getItem(STORAGE_KEY);
        if (!raw) return;
        var saved = JSON.parse(raw);
        if (!saved || !saved.idToken || !saved.refreshToken) return;
        state.idToken = saved.idToken;
        state.refreshToken = saved.refreshToken;
        state.email = saved.email || "";
        state.expiresAt = Number(saved.expiresAt || 0);
      } catch (err) {
        clearSession();
      }
    }

    function setBannerById(id, message, type) {
      var banner = $(id);
      if (!banner) return;
      banner.textContent = message || "";
      banner.className = "panel-banner" + (message ? " visible " + (type || "info") : "");
    }

    function setDashboardBanner(message, type) { setBannerById("dashboardBanner", message, type); }
    function setBanner(message, type) { setBannerById("panelBanner", message, type); }
    function setPropertyBanner(message, type) { setBannerById("propertyBanner", message, type); }
    function setUsersBanner(message, type) { setBannerById("usersBanner", message, type); }
    function setUserDetailBanner(message, type) { setBannerById("userDetailBanner", message, type); }
    function setMessageBanner(message, type) { setBannerById("messageBanner", message, type); }

    function setActiveSectionBanner(message, type) {
      var map = {
        dashboard: "dashboardBanner",
        users: "usersBanner",
        "user-detail": "userDetailBanner",
        verifications: "panelBanner",
        properties: "propertyBanner",
        messages: "messageBanner"
      };
      setBannerById(map[state.section] || "dashboardBanner", message, type);
    }

    function showSection(name) {
      state.section = name;
      var sections = document.querySelectorAll(".content-section");
      for (var i = 0; i < sections.length; i++) {
        sections[i].className = "content-section" + (sections[i].id === "section-" + name ? " active" : "");
      }
      var navItems = document.querySelectorAll("[data-section]");
      for (var j = 0; j < navItems.length; j++) {
        var nav = navItems[j].getAttribute("data-section");
        var active = nav === name || (name === "user-detail" && nav === "users");
        navItems[j].className = "nav-item" + (active ? " active" : "");
      }
    }

    function showToast(message) {
      var toast = $("toast");
      toast.textContent = message;
      toast.classList.add("visible");
      window.clearTimeout(showToast.timer);
      showToast.timer = window.setTimeout(function () {
        toast.classList.remove("visible");
      }, 2600);
    }

    function showLoginError(message) {
      var box = $("loginError");
      box.textContent = message || "";
      box.className = "inline-error" + (message ? " visible" : "");
    }

    function showLoginView(message) {
      $("loginView").style.display = "block";
      $("dashboardView").className = "dashboard";
      $("logoutBtn").hidden = true;
      $("sessionPill").className = "session-pill";
      $("sessionEmail").textContent = "";
      if (message) showLoginError(message);
    }

    function handleSessionExpired(message) {
      clearSession();
      state.verifications = [];
      state.properties = [];
      state.users = [];
      showLoginView(message || "Your session expired. Please sign in again.");
    }

    function setLoading(loading) {
      state.loading = loading;
      $("refreshBtn").disabled = loading;
      $("refreshBtn").textContent = loading ? "Refreshing..." : "Refresh";
    }

    function friendlyAuthError(payload) {
      var code = payload && payload.error && payload.error.message ? payload.error.message : "";
      var map = {
        "EMAIL_NOT_FOUND": "No account was found for this email.",
        "INVALID_PASSWORD": "The password is incorrect.",
        "INVALID_LOGIN_CREDENTIALS": "Email or password is incorrect.",
        "INVALID_EMAIL": "Enter a valid email address.",
        "USER_DISABLED": "This account has been disabled.",
        "TOO_MANY_ATTEMPTS_TRY_LATER": "Too many attempts. Try again later."
      };
      return map[code] || "Sign-in failed. Check your details and try again.";
    }

    async function refreshIdToken() {
      var body = new URLSearchParams();
      body.set("grant_type", "refresh_token");
      body.set("refresh_token", state.refreshToken);
      var response = await fetch("https://securetoken.googleapis.com/v1/token?key=" + encodeURIComponent(API_KEY), {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: body.toString()
      });
      var payload = await response.json().catch(function () { return null; });
      if (!response.ok || !payload || !payload.id_token) {
        throw { status: 401, message: "Your session expired. Please sign in again." };
      }
      state.idToken = payload.id_token;
      state.refreshToken = payload.refresh_token || state.refreshToken;
      state.expiresAt = Date.now() + (Number(payload.expires_in || 3600) * 1000);
      saveSession();
      return state.idToken;
    }

    function envelopeError(payload, status) {
      if (payload && payload.error && payload.error.message) return payload.error.message;
      if (status === 401) return "Your session expired. Please sign in again.";
      if (status === 403) return "This account does not have admin access.";
      return "The request could not be completed.";
    }

    async function authorizedFetch(path, options) {
      var opts = options || {};
      var headers = new Headers(opts.headers || {});
      headers.set("Accept", "application/json");
      if (state.idToken) headers.set("Authorization", "Bearer " + state.idToken);
      if (opts.body && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");

      var response = await fetch(path, { method: opts.method || "GET", headers: headers, body: opts.body });
      if (response.status === 401 && state.refreshToken && !opts._retried) {
        await refreshIdToken();
        return authorizedFetch(path, { method: opts.method, headers: opts.headers, body: opts.body, _retried: true });
      }
      var payload = await response.json().catch(function () { return null; });
      if (!response.ok) {
        var err = new Error(envelopeError(payload, response.status));
        err.status = response.status;
        err.payload = payload;
        throw err;
      }
      if (payload && payload.ok === false) {
        throw new Error(envelopeError(payload, response.status));
      }
      return payload ? payload.data : null;
    }

    function formatDate(ms) {
      if (!ms) return "Unknown date";
      try {
        return new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" }).format(new Date(ms));
      } catch (err) {
        return new Date(ms).toLocaleString();
      }
    }

    function formatPrice(amount, currency) {
      var value = Number(amount || 0);
      var code = currency || "ETB";
      return value.toLocaleString() + " " + code;
    }

    function safeImageSrc(value) {
      if (typeof value !== "string") return "";
      var trimmed = value.trim();
      if (trimmed.indexOf("data:image/") === 0) return trimmed;
      if (trimmed.indexOf("https://") === 0) return trimmed;
      return "";
    }

    function closeModal() {
      state.confirmAction = null;
      $("rejectReason").value = "";
      $("rejectReason").style.display = "block";
      $("confirmRejectBtn").textContent = "Confirm";
      $("confirmRejectBtn").className = "btn-primary btn-confirm-reject";
      $("modalError").textContent = "";
      $("modalError").className = "modal-error";
      $("confirmModal").className = "modal";
      $("confirmModal").setAttribute("aria-hidden", "true");
      document.removeEventListener("keydown", onConfirmKeydown);
    }

    function onConfirmKeydown(event) {
      if (event.key === "Escape") closeModal();
    }

    function openImagePreview(label, src) {
      $("imagePreviewTitle").textContent = label;
      $("imagePreviewImg").src = src;
      $("imagePreviewImg").alt = label + " preview";
      $("imagePreviewModal").className = "modal visible";
      $("imagePreviewModal").setAttribute("aria-hidden", "false");
      document.addEventListener("keydown", onPreviewKeydown);
    }

    function closeImagePreview() {
      $("imagePreviewModal").className = "modal";
      $("imagePreviewModal").setAttribute("aria-hidden", "true");
      $("imagePreviewImg").src = "";
      removePreviewKeydown();
    }

    function onPreviewKeydown(event) {
      if (event.key === "Escape") closeImagePreview();
    }

    function removePreviewKeydown() {
      document.removeEventListener("keydown", onPreviewKeydown);
    }

    function openRejectDialog(title, subtitle, onConfirm) {
      state.confirmAction = onConfirm;
      $("modalTitle").textContent = title;
      $("modalCopy").textContent = subtitle;
      $("rejectReason").value = "";
      $("modalError").textContent = "";
      $("modalError").className = "modal-error";
      $("confirmModal").className = "modal visible";
      $("confirmModal").setAttribute("aria-hidden", "false");
      document.addEventListener("keydown", onConfirmKeydown);
      $("rejectReason").focus();
    }

    function openConfirmDialog(title, subtitle, confirmLabel, onConfirm) {
      state.confirmAction = onConfirm;
      $("modalTitle").textContent = title;
      $("modalCopy").textContent = subtitle;
      $("rejectReason").value = "";
      $("rejectReason").style.display = "none";
      $("modalError").textContent = "";
      $("modalError").className = "modal-error";
      $("confirmRejectBtn").textContent = confirmLabel;
      $("confirmRejectBtn").className = "btn-primary btn-confirm-approve";
      $("confirmModal").className = "modal visible";
      $("confirmModal").setAttribute("aria-hidden", "false");
      document.addEventListener("keydown", onConfirmKeydown);
    }

    function openRejectReasonDialog(title, subtitle, onConfirm) {
      $("rejectReason").style.display = "block";
      $("confirmRejectBtn").textContent = "Reject";
      $("confirmRejectBtn").className = "btn-primary btn-confirm-reject";
      openRejectDialog(title, subtitle, onConfirm);
    }
`;