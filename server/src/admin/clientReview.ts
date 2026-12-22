export const adminClientReview = String.raw`    function createZoomImage(label, src) {
      var button = document.createElement("button");
      button.type = "button";
      button.className = "zoom-btn";
      button.setAttribute("aria-label", "Open " + label + " image");
      button.title = "View image";
      button.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><circle cx="11" cy="11" r="6.5"></circle><path d="M16 16l4.2 4.2"></path><path d="M11 8v6"></path><path d="M8 11h6"></path></svg>';
      button.addEventListener("click", function () { openImagePreview(label, src); });
      return button;
    }

    function statusBadgeClass(status) {
      var s = String(status || "").toUpperCase();
      if (s === "APPROVED" || s === "AVAILABLE") return "badge badge-active";
      if (s === "RESERVED" || s === "RENTED") return "badge badge-renter";
      if (s === "REJECTED" || s === "CANCELLED") return "badge badge-disabled";
      if (s === "CHANGES_REQUESTED" || s === "PENDING_REVIEW" || s === "PENDING") return "badge badge-owner";
      return "badge badge-pending";
    }

    function buildFigure(label, src, storageOptions) {
      var figure = makeEl("figure", "doc");
      figure.appendChild(makeEl("span", "doc-label", label));
      if (src) {
        var frame = makeEl("div", "doc-frame");
        var image = document.createElement("img");
        image.src = src;
        image.alt = label;
        image.loading = "lazy";
        frame.appendChild(image);
        frame.appendChild(createZoomImage(label, src));
        figure.appendChild(frame);
      } else if (storageOptions && storageOptions.slot && storageOptions.uid) {
        var placeholder = makeEl("div", "doc-missing");
        placeholder.appendChild(makeEl("span", "", "Stored securely."));
        var loadBtn = makeEl("button", "doc-load-btn", "Load image");
        loadBtn.type = "button";
        loadBtn.addEventListener("click", function () {
          loadVerificationSlotImage(figure, label, storageOptions.uid, storageOptions.slot, loadBtn);
        });
        placeholder.appendChild(loadBtn);
        figure.appendChild(placeholder);
      } else {
        figure.appendChild(makeEl("div", "doc-missing", "No image was provided."));
      }
      return figure;
    }

    async function loadVerificationSlotImage(figure, label, uid, slot, button) {
      button.disabled = true;
      button.textContent = "Loading...";
      try {
        var data = await authorizedFetch("/admin/verifications/" + encodeURIComponent(uid) + "/documents/" + encodeURIComponent(slot) + "/url");
        var url = safeImageSrc(data && data.url);
        if (!url) throw new Error("No preview URL returned.");
        var next = buildFigure(label, url);
        figure.parentNode.replaceChild(next, figure);
      } catch (err) {
        button.disabled = false;
        button.textContent = "Retry load";
        if (err && err.status === 401) { handleSessionExpired("Your session expired. Please sign in again."); return; }
        setBanner((err && err.message) || "Could not load document image.", "error");
      }
    }

    function buildVerificationCard(item) {
      var card = makeEl("article", "card");
      var head = makeEl("div", "card-head");
      var who = makeEl("div", "who");
      var row = makeEl("div", "user-row");
      row.appendChild(makeEl("div", "avatar", userInitials(item.userName || "User")));
      var meta = document.createElement("div");
      meta.appendChild(makeEl("p", "name", item.userName || "Unknown user"));
      meta.appendChild(makeEl("p", "email", item.userEmail || "No email address"));
      meta.appendChild(makeEl("p", "uid", "UID: " + (item.uid || "Unknown")));
      row.appendChild(meta);
      who.appendChild(row);
      head.appendChild(who);

      var badges = makeEl("div", "badges");
      badges.appendChild(makeEl("span", "badge " + (item.isOwner ? "badge-owner" : "badge-renter"), item.isOwner ? "Owner" : "Renter"));
      badges.appendChild(makeEl("span", statusBadgeClass(item.status), item.status || "PENDING_REVIEW"));
      head.appendChild(badges);
      card.appendChild(head);

      var docs = item.documents || {};
      var stored = Array.isArray(item.storedSlots) ? item.storedSlots : [];
      function slotOpts(slot) { return stored.indexOf(slot) !== -1 ? { uid: item.uid, slot: slot } : null; }
      var grid = makeEl("div", "doc-grid" + (item.isOwner ? " five" : ""));
      grid.appendChild(buildFigure("ID front", safeImageSrc(docs.idFront), slotOpts("ID_FRONT")));
      grid.appendChild(buildFigure("ID back", safeImageSrc(docs.idBack), slotOpts("ID_BACK")));
      grid.appendChild(buildFigure("Selfie", safeImageSrc(docs.selfie), slotOpts("SELFIE")));
      if (item.isOwner) {
        grid.appendChild(buildFigure("Ownership proof", safeImageSrc(docs.ownershipProof), slotOpts("OWNERSHIP_PROOF")));
        grid.appendChild(buildFigure("Business license", safeImageSrc(docs.businessLicense), slotOpts("BUSINESS_LICENSE")));
      }
      card.appendChild(grid);
      card.appendChild(makeEl("div", "meta-line", "Submitted " + formatDate(item.submittedAt)));

      if (String(item.status || "").toUpperCase() === "PENDING_REVIEW") {
        var actions = makeEl("div", "actions");
        var busy = state.busyId === "v:" + item.uid;
        var approveBtn = makeEl("button", "btn-action btn-approve", busy ? "Working..." : "Approve");
        approveBtn.type = "button";
        approveBtn.disabled = busy;
        approveBtn.addEventListener("click", function () { decideVerification(item, "APPROVE", ""); });

        var rejectBtn = makeEl("button", "btn-action btn-reject", "Reject");
        rejectBtn.type = "button";
        rejectBtn.disabled = busy;
        rejectBtn.addEventListener("click", function () {
          openRejectReasonDialog("Reject verification", "Reject " + (item.userName || "this user") + "? Add a short reason.", function (reason) {
            decideVerification(item, "REJECT", reason);
          });
        });
        actions.appendChild(approveBtn);
        actions.appendChild(rejectBtn);
        card.appendChild(actions);
      } else if (item.rejectionReason) {
        card.appendChild(makeEl("div", "meta-line", "Reason: " + item.rejectionReason));
      }
      return card;
    }

    function buildPropertyCard(item) {
      var card = makeEl("article", "card");
      var head = makeEl("div", "card-head");
      var who = makeEl("div", "who");
      who.appendChild(makeEl("p", "name", item.title || "Untitled listing"));
      who.appendChild(makeEl("div", "email", "Owner: " + (item.ownerName || "Unknown") + " - UID " + (item.ownerId || "Unknown")));
      head.appendChild(who);
      var badges = makeEl("div", "badges");
      badges.appendChild(makeEl("span", "badge badge-renter", String(item.category || "HOUSE")));
      var payStatus = String(item.listingPaymentStatus || "UNPAID").toUpperCase();
      var feeTotal = Number(item.listingFeePaidTotal || 0);
      var payLabel = payStatus === "PAID" ? "PAID · " + formatPrice(feeTotal, item.currency) : "PAYMENT: " + payStatus;
      var payBadgeClass = payStatus === "PAID" ? "badge badge-active" : (payStatus === "INITIATED" ? "badge badge-owner" : "badge badge-pending");
      badges.appendChild(makeEl("span", payBadgeClass, payLabel));
      badges.appendChild(makeEl("span", statusBadgeClass(item.status), String(item.status || "PENDING_REVIEW")));
      head.appendChild(badges);
      card.appendChild(head);

      var body = makeEl("div", "property-layout");
      var rawUrls = Array.isArray(item.images) ? item.images : [];
      var validUrls = [];
      for (var v = 0; v < rawUrls.length; v++) {
        var cleanSrc = safeImageSrc(rawUrls[v]);
        if (cleanSrc) validUrls.push(cleanSrc);
      }
      var images = makeEl("div", "property-images count-" + (validUrls.length <= 1 ? validUrls.length : "multi"));
      if (validUrls.length === 0) {
        images.appendChild(makeEl("div", "doc-missing", "No photos uploaded"));
      } else {
        for (var i = 0; i < validUrls.length; i++) {
          var label = "Photo " + (i + 1) + " of " + validUrls.length;
          var frame = makeEl("div", "doc-frame");
          var image = document.createElement("img");
          image.src = validUrls[i];
          image.alt = label;
          image.loading = "lazy";
          frame.appendChild(image);
          frame.appendChild(createZoomImage(label, validUrls[i]));
          images.appendChild(frame);
        }
      }
      body.appendChild(images);

      var info = makeEl("div", "property-main");
      info.appendChild(makeEl("h3", "property-title", item.title || "Untitled listing"));
      var price = makeEl("p", "property-price", formatPrice(item.pricePerMonth, item.currency));
      price.appendChild(makeEl("span", "", " / month"));
      info.appendChild(price);
      var meta = makeEl("div", "property-meta");
      meta.appendChild(makeEl("span", "", (item.location || "Unknown location") + (item.district ? ", " + item.district : "")));
      meta.appendChild(makeEl("span", "", String(item.bedrooms || 0) + " bed"));
      meta.appendChild(makeEl("span", "", String(item.bathrooms || 0) + " bath"));
      meta.appendChild(makeEl("span", "", String(item.areaM2 || 0) + " m2"));
      meta.appendChild(makeEl("span", "", validUrls.length + (validUrls.length === 1 ? " photo" : " photos")));
      info.appendChild(meta);

      var payBox = makeEl("div", "property-payment-box" + (payStatus === "PAID" ? " paid" : ""));
      var statusPart = document.createElement("span");
      statusPart.appendChild(makeEl("strong", "", "Listing fee: "));
      statusPart.appendChild(document.createTextNode(payStatus + (feeTotal > 0 ? " (" + formatPrice(feeTotal, item.currency) + ")" : "")));
      payBox.appendChild(statusPart);
      if (item.listingFeeTxRef) {
        var refPart = document.createElement("span");
        refPart.appendChild(makeEl("strong", "", "Ref: "));
        refPart.appendChild(document.createTextNode(item.listingFeeTxRef));
        payBox.appendChild(refPart);
      }
      if (item.paidForPrice) {
        var paidPricePart = document.createElement("span");
        paidPricePart.appendChild(makeEl("strong", "", "Paid for price: "));
        paidPricePart.appendChild(document.createTextNode(formatPrice(item.paidForPrice, item.currency)));
        payBox.appendChild(paidPricePart);
      }
      if (item.listingFeePaidAt) {
        var paidAtPart = document.createElement("span");
        paidAtPart.appendChild(makeEl("strong", "", "Paid at: "));
        paidAtPart.appendChild(document.createTextNode(formatDate(item.listingFeePaidAt)));
        payBox.appendChild(paidAtPart);
      }
      info.appendChild(payBox);

      if (item.description) info.appendChild(makeEl("p", "property-desc", item.description));
      info.appendChild(makeEl("div", "meta-line", "Submitted " + formatDate(item.createdAt) + " · Listing ID " + item.id));
      body.appendChild(info);
      card.appendChild(body);

      var propStatus = String(item.status || "").toUpperCase();
      var reviewable = propStatus === "PENDING" || propStatus === "PENDING_REVIEW" || propStatus === "CHANGES_REQUESTED";
      if (reviewable) {
        var actions = makeEl("div", "actions");
        var busy = state.busyId === "p:" + item.id;
        var approveBtn = makeEl("button", "btn-action btn-approve", busy ? "Working..." : "Approve Listing");
        approveBtn.type = "button";
        approveBtn.disabled = busy;
        approveBtn.addEventListener("click", function () { decideProperty(item, "APPROVE", ""); });

        var changesBtn = makeEl("button", "btn-action", "Request Changes");
        changesBtn.type = "button";
        changesBtn.disabled = busy;
        changesBtn.addEventListener("click", function () {
          openRejectReasonDialog(
            "Request Listing Changes",
            "Write adjustment instructions for \"" + (item.title || "this listing") + "\". The owner can edit and resubmit.",
            function (comment) { decideProperty(item, "REQUEST_CHANGES", comment); }
          );
        });

        var rejectBtn = makeEl("button", "btn-action btn-reject", "Reject");
        rejectBtn.type = "button";
        rejectBtn.disabled = busy;
        rejectBtn.addEventListener("click", function () {
          openRejectReasonDialog(
            "Reject listing",
            "Reject \"" + (item.title || "this listing") + "\"? The owner will see your reason.",
            function (reason) { decideProperty(item, "REJECT", reason); }
          );
        });
        actions.appendChild(approveBtn);
        actions.appendChild(changesBtn);
        actions.appendChild(rejectBtn);
        card.appendChild(actions);
      } else if (item.rejectionReason || item.adminComment) {
        card.appendChild(makeEl("div", "meta-line", "Note: " + (item.rejectionReason || item.adminComment)));
      }
      return card;
    }

    function buildEmptyState(icon, title, subtitle) {
      var empty = makeEl("div", "empty");
      empty.appendChild(makeEl("div", "empty-icon", icon));
      empty.appendChild(makeEl("p", "empty-title", title));
      empty.appendChild(makeEl("p", "empty-sub", subtitle));
      return empty;
    }

    function renderVerifications() {
      var container = $("cardsContainer");
      container.innerHTML = "";
      var count = state.verifications.length;
      var label = count === 1 ? "request" : "requests";
      $("panelSubtitle").textContent = count + " " + label + " in " + state.statusFilter.toLowerCase().replace(/_/g, " ") + ".";
      if (count === 0) {
        container.appendChild(buildEmptyState("OK", "No verification requests", "There is nothing to review for this filter."));
        return;
      }
      for (var i = 0; i < state.verifications.length; i++) {
        container.appendChild(buildVerificationCard(state.verifications[i]));
      }
    }

    function renderProperties() {
      var container = $("propertyCardsContainer");
      container.innerHTML = "";
      var count = state.properties.length;
      var label = count === 1 ? "listing" : "listings";
      $("propertySubtitle").textContent = count + " " + label + " in " + state.propertyStatusFilter.toLowerCase().replace(/_/g, " ") + ".";
      if (count === 0) {
        container.appendChild(buildEmptyState("OK", "No property listings", "There is nothing to review for this filter."));
        return;
      }
      for (var i = 0; i < state.properties.length; i++) {
        container.appendChild(buildPropertyCard(state.properties[i]));
      }
    }

    function render() {
      renderStats();
      renderUsers();
      renderVerifications();
      renderProperties();
    }
`;