export const adminClientUsers = String.raw`    function userInitials(name) {
      var parts = String(name || "").trim().split(/\s+/).filter(Boolean);
      if (!parts.length) return "U";
      return (parts[0][0] + (parts[1] ? parts[1][0] : "")).toUpperCase();
    }

    function setUserFilterButtons() {
      var roleButtons = document.querySelectorAll("[data-user-role]");
      for (var i = 0; i < roleButtons.length; i++) {
        var role = roleButtons[i].getAttribute("data-user-role");
        roleButtons[i].className = "filter-chip" + (role === state.userRoleFilter ? " active" : "");
      }
      var statusButtons = document.querySelectorAll("[data-user-status]");
      for (var j = 0; j < statusButtons.length; j++) {
        var status = statusButtons[j].getAttribute("data-user-status");
        statusButtons[j].className = "filter-chip" + (status === state.userStatusFilter ? " active" : "");
      }
    }

    function renderStats() {
      $("statUsers").textContent = String(state.userStats.total || 0);
      $("statOwners").textContent = String(state.userStats.owners || 0);
      $("statRenters").textContent = String(state.userStats.renters || 0);
      $("statActive").textContent = String(state.userStats.active || 0);
      $("statDisabled").textContent = String(state.userStats.disabled || 0);
      $("statPending").textContent = String(state.pendingCounts.verifications || 0);
      $("statListings").textContent = String(state.pendingCounts.properties || 0);
    }

    function renderUserDetail() {
      var container = $("userDetailContainer");
      container.innerHTML = "";
      var user = state.selectedUser;
      if (!user) {
        container.appendChild(buildEmptyState("U", "No user selected", "Click View on a user to see details and send a message."));
        $("selectedUserSubtitle").textContent = "Select a user to view details and send a message.";
        return;
      }

      $("selectedUserSubtitle").textContent = "Send an in-app message as RentEasy.";
      var card = makeEl("div", "card");
      var head = makeEl("div", "card-head");
      var row = makeEl("div", "user-row");
      row.appendChild(makeEl("div", "avatar", userInitials(user.fullName)));
      var meta = document.createElement("div");
      meta.appendChild(makeEl("div", "name", user.fullName || "Unnamed user"));
      meta.appendChild(makeEl("div", "email", user.email || "No registered email"));
      meta.appendChild(makeEl("div", "uid", "UID: " + user.uid));
      row.appendChild(meta);
      head.appendChild(row);
      var badges = makeEl("div", "badges");
      badges.appendChild(makeEl("span", "badge " + (user.role === "OWNER" ? "badge-owner" : user.role === "ADMIN" ? "badge-admin" : "badge-renter"), user.role || "RENTER"));
      badges.appendChild(makeEl("span", "badge " + (user.disabled ? "badge-disabled" : "badge-active"), user.disabled ? "Disabled" : "Active"));
      head.appendChild(badges);
      card.appendChild(head);

      var info = makeEl("div", "property-meta");
      info.appendChild(makeEl("span", "", "Phone: " + (user.phone || "N/A")));
      info.appendChild(makeEl("span", "", "Verification: " + (user.verificationLevel || "BASIC")));
      info.appendChild(makeEl("span", "", "Created: " + (user.createdAt ? formatDate(user.createdAt) : "Unknown")));
      card.appendChild(info);

      card.appendChild(makeEl("div", "card-divider"));
      var form = makeEl("div", "");
      form.style.marginTop = "16px";
      form.style.display = "grid";
      form.style.gap = "12px";

      var subjectField = makeEl("div", "field");
      subjectField.appendChild(makeEl("label", "", "Subject"));
      var subjectInput = document.createElement("input");
      subjectInput.id = "detailSubject";
      subjectInput.className = "filter-input";
      subjectInput.type = "text";
      subjectInput.maxLength = 120;
      subjectInput.placeholder = "RentEasy message";
      subjectField.appendChild(subjectInput);
      form.appendChild(subjectField);

      var messageField = makeEl("div", "field");
      messageField.appendChild(makeEl("label", "", "Message"));
      var messageInput = document.createElement("textarea");
      messageInput.id = "detailMessage";
      messageInput.className = "filter-input";
      messageInput.maxLength = 2000;
      messageInput.placeholder = "Write message to this user...";
      messageInput.style.minHeight = "140px";
      messageInput.style.resize = "vertical";
      messageField.appendChild(messageInput);
      form.appendChild(messageField);

      var sendBtn = makeEl("button", "btn-primary", "Send message");
      sendBtn.type = "button";
      sendBtn.id = "detailSendBtn";
      sendBtn.style.width = "fit-content";
      sendBtn.addEventListener("click", function () { sendMessageToSelectedUser(); });
      form.appendChild(sendBtn);

      card.appendChild(form);
      container.appendChild(card);
    }

    function selectUser(user) {
      state.selectedUser = user;
      renderUserDetail();
      showSection("user-detail");
    }

    function buildUserRow(user) {
      var tr = document.createElement("tr");

      var nameTd = document.createElement("td");
      var nameWrap = makeEl("div", "user-row");
      nameWrap.appendChild(makeEl("div", "avatar", userInitials(user.fullName)));
      var meta = document.createElement("div");
      meta.appendChild(makeEl("div", "user-name", user.fullName || "Unnamed user"));
      meta.appendChild(makeEl("div", "user-sub", user.email || "No email"));
      meta.appendChild(makeEl("div", "uid", "UID: " + (user.uid || "")));
      nameWrap.appendChild(meta);
      nameTd.appendChild(nameWrap);

      var roleTd = document.createElement("td");
      roleTd.appendChild(makeEl("span", "badge " + (user.role === "OWNER" ? "badge-owner" : user.role === "ADMIN" ? "badge-admin" : "badge-renter"), user.role || "RENTER"));

      var verifyTd = document.createElement("td");
      verifyTd.appendChild(makeEl("span", "badge badge-pending", user.verificationLevel || "BASIC"));

      var statusTd = document.createElement("td");
      statusTd.appendChild(makeEl("span", "badge " + (user.disabled ? "badge-disabled" : "badge-active"), user.disabled ? "Disabled" : "Active"));

      var createdTd = document.createElement("td");
      createdTd.textContent = user.createdAt ? formatDate(user.createdAt) : "Unknown";

      var actionTd = document.createElement("td");
      var actions = makeEl("div", "filters");
      var viewBtn = makeEl("button", "btn-action", "View");
      viewBtn.type = "button";
      viewBtn.addEventListener("click", function () { selectUser(user); });
      actions.appendChild(viewBtn);

      var jwt = decodeJwtPayload(state.idToken) || {};
      var isSelf = user.uid === (jwt.user_id || jwt.sub);
      var busy = state.busyId === "u:" + user.uid;
      var toggleBtn = makeEl("button", user.disabled ? "btn-action btn-approve" : "btn-action btn-danger-soft", busy ? "Working..." : (user.disabled ? "Enable" : "Disable"));
      toggleBtn.type = "button";
      toggleBtn.disabled = busy || isSelf || user.role === "ADMIN";
      toggleBtn.addEventListener("click", function () { confirmUserStatusChange(user); });
      actions.appendChild(toggleBtn);
      actionTd.appendChild(actions);

      tr.appendChild(nameTd);
      tr.appendChild(roleTd);
      tr.appendChild(verifyTd);
      tr.appendChild(statusTd);
      tr.appendChild(createdTd);
      tr.appendChild(actionTd);
      return tr;
    }

    function renderUsers() {
      var container = $("usersContainer");
      container.innerHTML = "";
      setUserFilterButtons();

      var label = state.users.length === 1 ? "user" : "users";
      var capNote = (state.userStats.total || 0) >= 200 ? " (showing first 200)" : "";
      $("usersSubtitle").textContent = state.users.length + " " + label + " shown. Total accounts: " + (state.userStats.total || 0) + capNote + ".";

      if (state.users.length === 0) {
        container.appendChild(buildEmptyState("U", "No users found", "Try a different role, status, or search."));
      } else {
        var table = makeEl("table", "users-table");
        var thead = document.createElement("thead");
        thead.innerHTML = "<tr><th>User</th><th>Role</th><th>Verification</th><th>Status</th><th>Created</th><th>Action</th></tr>";
        table.appendChild(thead);
        var tbody = document.createElement("tbody");
        for (var i = 0; i < state.users.length; i++) {
          tbody.appendChild(buildUserRow(state.users[i]));
        }
        table.appendChild(tbody);
        container.appendChild(table);
      }

      if (state.selectedUser) {
        var fresh = null;
        for (var j = 0; j < state.users.length; j++) {
          if (state.users[j].uid === state.selectedUser.uid) { fresh = state.users[j]; break; }
        }
        if (fresh) {
          var statusChanged = fresh.disabled !== state.selectedUser.disabled;
          state.selectedUser = fresh;
          if (statusChanged && state.section !== "user-detail") renderUserDetail();
        }
      }
    }

    function confirmUserStatusChange(user) {
      var nextDisabled = !user.disabled;
      var title = nextDisabled ? "Disable account" : "Enable account";
      var copy = nextDisabled
        ? "Disable " + (user.fullName || "this user") + "? They will not be able to sign in."
        : "Enable " + (user.fullName || "this user") + "? They will be able to sign in again.";
      openConfirmDialog(title, copy, nextDisabled ? "Disable user" : "Enable user", function () {
        updateUserStatus(user, nextDisabled);
      });
    }

    async function loadUsers() {
      var query = "?role=" + encodeURIComponent(state.userRoleFilter) +
        "&status=" + encodeURIComponent(state.userStatusFilter) +
        "&q=" + encodeURIComponent(state.userQuery);
      var data = await authorizedFetch("/admin/users" + query);
      state.users = (data && data.users) || [];
      state.userStats = {
        total: (data && data.total) || 0,
        owners: (data && data.owners) || 0,
        renters: (data && data.renters) || 0,
        active: (data && data.active) || 0,
        disabled: (data && data.disabled) || 0
      };
    }

    async function updateUserStatus(user, disabled) {
      if (state.busyId) return;
      state.busyId = "u:" + user.uid;
      renderUsers();
      try {
        await authorizedFetch("/admin/users/" + encodeURIComponent(user.uid) + "/status", {
          method: "POST",
          body: JSON.stringify({ disabled: disabled })
        });
        state.busyId = "";
        showToast(disabled ? "User disabled." : "User enabled.");
        await refreshAll();
      } catch (err) {
        state.busyId = "";
        if (err && err.status === 401) { handleSessionExpired("Your session expired. Please sign in again."); return; }
        setUsersBanner((err && err.message) || "Could not update user.", "error");
        renderUsers();
      }
    }
`;