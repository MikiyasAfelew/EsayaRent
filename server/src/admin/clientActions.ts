export const adminClientActions = String.raw`    async function loadMessages() {
      var data = await authorizedFetch("/admin/messages");
      state.messages = (data && data.messages) || [];
    }

    function renderMessages() {
      var container = $("messagesContainer");
      container.innerHTML = "";
      var count = state.messages.length;
      $("messagesSubtitle").textContent = count + (count === 1 ? " message" : " messages") + " sent by RentEasy.";
      if (!count) {
        container.appendChild(buildEmptyState("M", "No messages yet", "Messages you send to users will appear here."));
        return;
      }
      for (var i = 0; i < state.messages.length; i++) {
        var msg = state.messages[i];
        var card = makeEl("div", "card");
        var head = makeEl("div", "card-head");
        var left = document.createElement("div");
        left.appendChild(makeEl("p", "name", msg.subject || "Message"));
        left.appendChild(makeEl("p", "email", "To: " + (msg.userName || "User") + (msg.userEmail ? " (" + msg.userEmail + ")" : "")));
        head.appendChild(left);
        head.appendChild(makeEl("span", "badge badge-renter", msg.fromName || "RentEasy"));
        card.appendChild(head);
        card.appendChild(makeEl("p", "property-desc", msg.message || ""));
        card.appendChild(makeEl("div", "meta-line", formatDate(msg.createdAt)));
        container.appendChild(card);
      }
    }

    async function loadVerifications() {
      var data = await authorizedFetch("/admin/verifications?status=" + encodeURIComponent(state.statusFilter));
      state.verifications = (data && data.verifications) || [];
      if (state.statusFilter === "PENDING_REVIEW") {
        state.pendingCounts.verifications = state.verifications.length;
      }
    }

    async function loadProperties() {
      var data = await authorizedFetch("/admin/properties?status=" + encodeURIComponent(state.propertyStatusFilter));
      state.properties = (data && data.properties) || [];
      if (state.propertyStatusFilter === "PENDING_REVIEW") {
        state.pendingCounts.properties = state.properties.length;
      }
    }

    async function loadPendingCounts() {
      var tasks = [];
      if (state.statusFilter !== "PENDING_REVIEW") {
        tasks.push(authorizedFetch("/admin/verifications?status=PENDING_REVIEW").then(function (d) {
          state.pendingCounts.verifications = ((d && d.verifications) || []).length;
        }));
      }
      if (state.propertyStatusFilter !== "PENDING_REVIEW") {
        tasks.push(authorizedFetch("/admin/properties?status=PENDING_REVIEW").then(function (d) {
          state.pendingCounts.properties = ((d && d.properties) || []).length;
        }));
      }
      if (tasks.length) await Promise.all(tasks);
    }

    async function runScopedLoad(bannerFn, loader, renderFn, fallbackError) {
      bannerFn("", "info");
      try {
        await loader();
        renderFn();
        renderStats();
        return true;
      } catch (err) {
        if (err && err.status === 401) { handleSessionExpired("Your session expired. Please sign in again."); return false; }
        bannerFn((err && err.message) || fallbackError, "error");
        return false;
      }
    }

    async function refreshAll() {
      if (state.loading) return;
      setLoading(true);
      setBanner("", "info");
      setPropertyBanner("", "info");
      setUsersBanner("", "info");
      setMessageBanner("", "info");
      setDashboardBanner("Refreshing admin data...", "info");
      try {
        var settled = await Promise.allSettled([
          loadUsers(),
          loadVerifications(),
          loadProperties(),
          loadMessages(),
          loadPendingCounts()
        ]);
        var errors = [];
        for (var s = 0; s < settled.length; s++) {
          if (settled[s].status === "rejected") {
            var reason = settled[s].reason;
            if (reason && reason.status === 401) {
              handleSessionExpired("Your session expired. Please sign in again.");
              return;
            }
            errors.push((reason && reason.message) || "Request failed.");
          }
        }
        render();
        renderMessages();
        if (errors.length > 0) {
          setActiveSectionBanner("Some data failed to load: " + errors[0], "error");
          if (state.section !== "dashboard") setDashboardBanner("Some data failed to load: " + errors[0], "error");
        } else {
          setDashboardBanner("Use the sidebar to manage users, verifications, properties, and messages.", "info");
        }
      } finally {
        setLoading(false);
      }
    }

    async function sendMessageToSelectedUser() {
      var user = state.selectedUser;
      if (!user) { setUserDetailBanner("Select a user first.", "error"); return; }
      var subject = $("detailSubject").value.trim();
      var message = $("detailMessage").value.trim();
      if (!subject || !message) { setUserDetailBanner("Subject and message are required.", "error"); return; }

      var btn = $("detailSendBtn");
      btn.disabled = true;
      btn.textContent = "Sending...";
      setUserDetailBanner("", "info");
      try {
        await authorizedFetch("/admin/messages", {
          method: "POST",
          body: JSON.stringify({ userId: user.uid, subject: subject, message: message })
        });
        $("detailSubject").value = "";
        $("detailMessage").value = "";
        showToast("Message sent to " + (user.fullName || "user") + ".");
        setUserDetailBanner("Message sent in app as RentEasy.", "info");
        await loadMessages();
        renderMessages();
      } catch (err) {
        if (err && err.status === 401) { handleSessionExpired("Your session expired. Please sign in again."); return; }
        setUserDetailBanner((err && err.message) || "Could not send message.", "error");
      } finally {
        btn.disabled = false;
        btn.textContent = "Send message";
      }
    }

    async function decideVerification(item, decision, reason) {
      if (state.busyId) return;
      state.busyId = "v:" + item.uid;
      renderVerifications();
      try {
        var payload = { decision: decision };
        if (reason) payload.reason = reason;
        await authorizedFetch("/admin/verifications/" + encodeURIComponent(item.uid) + "/decision", {
          method: "POST",
          body: JSON.stringify(payload)
        });
        state.busyId = "";
        showToast(decision === "APPROVE" ? "Verification approved." : "Verification rejected.");
        await Promise.all([loadVerifications(), loadUsers(), loadPendingCounts()]);
        render();
      } catch (err) {
        state.busyId = "";
        if (err && err.status === 401) { handleSessionExpired("Your session expired. Please sign in again."); return; }
        setBanner((err && err.message) || "Could not update verification.", "error");
        renderVerifications();
      }
    }

    async function decideProperty(item, decision, reason) {
      if (state.busyId) return;
      state.busyId = "p:" + item.id;
      setPropertyBanner("", "info");
      renderProperties();
      try {
        var payload = { decision: decision };
        if (reason) payload.comment = reason;
        await authorizedFetch("/admin/properties/" + encodeURIComponent(item.id) + "/review", {
          method: "POST",
          body: JSON.stringify(payload)
        });
        state.busyId = "";
        var msg = decision === "APPROVE" ? "Listing approved and published." : (decision === "REQUEST_CHANGES" ? "Adjustment comment sent to owner." : "Listing rejected.");
        showToast(msg);
        await Promise.all([loadProperties(), loadPendingCounts()]);
        renderProperties();
        renderStats();
      } catch (err) {
        state.busyId = "";
        if (err && err.status === 401) { handleSessionExpired("Your session expired. Please sign in again."); return; }
        setPropertyBanner((err && err.message) || "Could not update listing.", "error");
        renderProperties();
      }
    }

    async function openPanel() {
      var payload = decodeJwtPayload(state.idToken);
      var email = (payload && (payload.email || payload.user_id)) || state.email || "Admin";
      state.email = String(email);
      $("sessionEmail").textContent = state.email;
      $("sessionPill").className = "session-pill visible";
      $("logoutBtn").hidden = false;
      $("loginView").style.display = "none";
      $("dashboardView").className = "dashboard visible";
      $("loginError").textContent = "";
      $("loginError").className = "inline-error";
      showSection(state.section || "dashboard");
      await refreshAll();
    }

    async function submitLogin(event) {
      event.preventDefault();
      if (!API_KEY) { showLoginError("This server is missing FIREBASE_WEB_API_KEY. Add it before using the admin page."); return; }
      var email = $("email").value.trim();
      var password = $("password").value;
      if (!email || !password) { showLoginError("Email and password are required."); return; }
      showLoginError("");
      $("loginBtn").disabled = true;
      $("loginBtn").textContent = "Signing in...";
      try {
        var response = await fetch("https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + encodeURIComponent(API_KEY), {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ email: email, password: password, returnSecureToken: true })
        });
        var payload = await response.json().catch(function () { return null; });
        if (!response.ok || !payload || !payload.idToken) throw new Error(friendlyAuthError(payload));
        state.idToken = payload.idToken;
        state.refreshToken = payload.refreshToken;
        state.email = payload.email || email;
        state.expiresAt = Date.now() + (Number(payload.expiresIn || 3600) * 1000);
        saveSession();
        await openPanel();
      } catch (err) {
        clearSession();
        showLoginError((err && err.message) || "Sign-in failed. Please try again.");
      } finally {
        $("loginBtn").disabled = false;
        $("loginBtn").textContent = "Sign in";
      }
    }

    function bindEvents() {
      $("loginForm").addEventListener("submit", submitLogin);
      $("logoutBtn").addEventListener("click", function () {
        clearSession();
        state.verifications = []; state.properties = []; state.users = []; state.messages = []; state.selectedUser = null;
        showLoginView("");
        $("password").value = "";
      });
      $("refreshBtn").addEventListener("click", refreshAll);
      $("refreshMessagesBtn").addEventListener("click", async function () {
        var btn = $("refreshMessagesBtn");
        btn.disabled = true;
        btn.textContent = "Refreshing...";
        var ok = await runScopedLoad(setMessageBanner, loadMessages, renderMessages, "Could not load messages.");
        btn.disabled = false;
        btn.textContent = "Refresh messages";
        if (ok) showToast("Messages refreshed.");
      });
      $("backToUsersBtn").addEventListener("click", function () { showSection("users"); });

      var navItems = document.querySelectorAll("[data-section]");
      for (var n = 0; n < navItems.length; n++) {
        navItems[n].addEventListener("click", function (event) {
          var section = event.currentTarget.getAttribute("data-section");
          if (section) showSection(section);
        });
      }

      var statusButtons = document.querySelectorAll("[data-status]");
      for (var i = 0; i < statusButtons.length; i++) {
        statusButtons[i].addEventListener("click", function (event) {
          var next = event.currentTarget.getAttribute("data-status");
          if (!next || next === state.statusFilter) return;
          state.statusFilter = next;
          for (var j = 0; j < statusButtons.length; j++) { statusButtons[j].className = "filter-chip" + (statusButtons[j].getAttribute("data-status") === next ? " active" : ""); }
          runScopedLoad(setBanner, loadVerifications, renderVerifications, "Could not load verifications.");
        });
      }

      var propertyButtons = document.querySelectorAll("[data-property-status]");
      for (var p = 0; p < propertyButtons.length; p++) {
        propertyButtons[p].addEventListener("click", function (event) {
          var next = event.currentTarget.getAttribute("data-property-status");
          if (!next || next === state.propertyStatusFilter) return;
          state.propertyStatusFilter = next;
          for (var k = 0; k < propertyButtons.length; k++) { propertyButtons[k].className = "filter-chip" + (propertyButtons[k].getAttribute("data-property-status") === next ? " active" : ""); }
          runScopedLoad(setPropertyBanner, loadProperties, renderProperties, "Could not load properties.");
        });
      }

      var roleButtons = document.querySelectorAll("[data-user-role]");
      for (var r = 0; r < roleButtons.length; r++) {
        roleButtons[r].addEventListener("click", function (event) {
          var next = event.currentTarget.getAttribute("data-user-role");
          if (!next || next === state.userRoleFilter) return;
          state.userRoleFilter = next;
          setUserFilterButtons();
          runScopedLoad(setUsersBanner, loadUsers, renderUsers, "Could not load users.");
        });
      }

      var userStatusButtons = document.querySelectorAll("[data-user-status]");
      for (var u = 0; u < userStatusButtons.length; u++) {
        userStatusButtons[u].addEventListener("click", function (event) {
          var next = event.currentTarget.getAttribute("data-user-status");
          if (!next || next === state.userStatusFilter) return;
          state.userStatusFilter = next;
          setUserFilterButtons();
          runScopedLoad(setUsersBanner, loadUsers, renderUsers, "Could not load users.");
        });
      }

      var searchTimer = null;
      $("userSearch").addEventListener("input", function () {
        window.clearTimeout(searchTimer);
        searchTimer = window.setTimeout(function () {
          state.userQuery = $("userSearch").value.trim();
          runScopedLoad(setUsersBanner, loadUsers, renderUsers, "Could not load users.");
        }, 250);
      });
      $("userSearch").addEventListener("keydown", function (event) {
        if (event.key !== "Enter") return;
        event.preventDefault();
        window.clearTimeout(searchTimer);
        state.userQuery = $("userSearch").value.trim();
        runScopedLoad(setUsersBanner, loadUsers, renderUsers, "Could not load users.");
      });

      $("cancelModalBtn").addEventListener("click", closeModal);
      $("confirmModal").addEventListener("click", function (event) { if (event.target === $("confirmModal")) closeModal(); });
      $("closePreviewBtn").addEventListener("click", closeImagePreview);
      $("imagePreviewModal").addEventListener("click", function (event) { if (event.target === $("imagePreviewModal")) closeImagePreview(); });
      $("confirmRejectBtn").addEventListener("click", function () {
        if (!state.confirmAction) return closeModal();
        var reason = $("rejectReason").value.trim();
        if ($("rejectReason").style.display !== "none" && !reason) {
          $("modalError").textContent = "A reason is required.";
          $("modalError").className = "modal-error visible";
          $("rejectReason").focus();
          return;
        }
        var action = state.confirmAction;
        closeModal();
        action(reason);
      });
    }

    restoreSession();
    bindEvents();
    if (state.idToken && state.refreshToken) {
      openPanel().catch(function () { handleSessionExpired("Your session expired. Please sign in again."); });
    } else {
      showLoginView("");
    }
  })();
  </script>`;