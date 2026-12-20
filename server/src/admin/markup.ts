export const adminMarkup = String.raw`  <div class="page">
    <header class="topbar">
      <div>
        <div class="brand">
          <span class="brand-mark" aria-hidden="true"></span>
          <p class="eyebrow">RentEasy</p>
        </div>
        <h1>Admin console</h1>
        <p class="subtitle">Manage users, reviews, and messages from one place.</p>
      </div>
      <div class="topbar-actions">
        <div id="sessionPill" class="session-pill" aria-live="polite">
          <span class="session-dot" aria-hidden="true"></span>
          <span id="sessionEmail"></span>
        </div>
        <button id="logoutBtn" class="btn-secondary" type="button" hidden>Sign out</button>
      </div>
    </header>

    <section id="loginView" class="panel login-panel">
      <h2 class="panel-title">Admin sign in</h2>
      <p class="panel-copy">Use your RentEasy admin email and password.</p>
      <form id="loginForm" class="login-form" novalidate>
        <div class="field">
          <label for="email">Email</label>
          <input id="email" name="email" type="email" autocomplete="username" spellcheck="false" placeholder="admin@renteasy.app" required />
        </div>
        <div class="field">
          <label for="password">Password</label>
          <input id="password" name="password" type="password" autocomplete="current-password" placeholder="Password" required />
        </div>
        <button id="loginBtn" class="btn-primary" type="submit">Sign in</button>
      </form>
      <div id="loginError" class="inline-error" role="alert"></div>
    </section>

    <main id="dashboardView" class="dashboard" aria-live="polite">
      <div class="app-shell">
        <aside class="sidebar panel">
          <p class="sidebar-title">Menu</p>
          <button class="nav-item active" type="button" data-section="dashboard">Dashboard</button>
          <button class="nav-item" type="button" data-section="users">Users</button>
          <button class="nav-item" type="button" data-section="verifications">Verifications</button>
          <button class="nav-item" type="button" data-section="properties">Properties</button>
          <button class="nav-item" type="button" data-section="messages">Messages</button>
        </aside>

        <div class="content">
          <section id="section-dashboard" class="content-section active">
            <div class="toolbar">
              <div>
                <h2 class="toolbar-title">Dashboard</h2>
                <p class="toolbar-copy">Overview of users and review queues.</p>
              </div>
              <button id="refreshBtn" class="btn-secondary" type="button">Refresh</button>
            </div>
            <section class="stats" aria-label="Dashboard summary">
              <article class="stat"><span class="stat-label">Total users</span><span id="statUsers" class="stat-value">0</span></article>
              <article class="stat"><span class="stat-label">Owners</span><span id="statOwners" class="stat-value accent">0</span></article>
              <article class="stat"><span class="stat-label">Renters</span><span id="statRenters" class="stat-value">0</span></article>
              <article class="stat"><span class="stat-label">Active users</span><span id="statActive" class="stat-value accent">0</span></article>
              <article class="stat"><span class="stat-label">Disabled users</span><span id="statDisabled" class="stat-value danger">0</span></article>
              <article class="stat"><span class="stat-label">Pending IDs</span><span id="statPending" class="stat-value warn">0</span></article>
              <article class="stat"><span class="stat-label">Pending listings</span><span id="statListings" class="stat-value accent">0</span></article>
            </section>
            <div id="dashboardBanner" class="panel-banner visible info">Use the sidebar to manage users, verifications, properties, and messages.</div>
          </section>

          <section id="section-users" class="content-section">
            <section class="panel review-panel">
              <div class="panel-header">
                <div>
                  <h2>User management</h2>
                  <p id="usersSubtitle">View users, filter by role, and enable or disable accounts.</p>
                </div>
                <div class="filters" aria-label="User filters">
                  <input id="userSearch" class="filter-input" type="search" placeholder="Search name, email, phone" style="max-width:260px;" />
                  <div class="filter-group" role="group" aria-label="Role filter">
                    <span class="filter-label">Role</span>
                    <button class="filter-chip active" type="button" data-user-role="ALL">All</button>
                    <button class="filter-chip" type="button" data-user-role="OWNER">Owners</button>
                    <button class="filter-chip" type="button" data-user-role="RENTER">Renters</button>
                  </div>
                  <div class="filter-group" role="group" aria-label="Status filter">
                    <span class="filter-label">Status</span>
                    <button class="filter-chip active" type="button" data-user-status="ALL">Any</button>
                    <button class="filter-chip" type="button" data-user-status="ACTIVE">Active</button>
                    <button class="filter-chip" type="button" data-user-status="DISABLED">Disabled</button>
                  </div>
                </div>
              </div>
              <div id="usersBanner" class="panel-banner" role="status"></div>
              <div id="usersContainer" class="cards table-wrap"></div>
            </section>
          </section>

          <section id="section-user-detail" class="content-section">
            <section class="panel review-panel">
              <div class="panel-header">
                <div>
                  <h2>User details</h2>
                  <p id="selectedUserSubtitle">View user details and send a message.</p>
                </div>
                <button id="backToUsersBtn" class="btn-secondary" type="button">Back to users</button>
              </div>
              <div id="userDetailBanner" class="panel-banner" role="status"></div>
              <div id="userDetailContainer" class="cards">
                <div class="empty">
                  <div class="empty-icon">U</div>
                  <p class="empty-title">No user selected</p>
                  <p class="empty-sub">Go back and click View on a user.</p>
                </div>
              </div>
            </section>
          </section>

          <section id="section-verifications" class="content-section">
            <section class="panel review-panel">
              <div class="panel-header">
                <div>
                  <h2>Identity verifications</h2>
                  <p id="panelSubtitle">Loading verification requests...</p>
                </div>
                <div class="filters" aria-label="Verification filters">
                  <button class="filter-chip active" type="button" data-status="PENDING_REVIEW">Pending</button>
                  <button class="filter-chip" type="button" data-status="APPROVED">Approved</button>
                  <button class="filter-chip" type="button" data-status="REJECTED">Rejected</button>
                  <button class="filter-chip" type="button" data-status="ALL">All</button>
                </div>
              </div>
              <div id="panelBanner" class="panel-banner" role="status"></div>
              <div id="cardsContainer" class="cards"></div>
            </section>
          </section>

          <section id="section-properties" class="content-section">
            <section class="panel review-panel">
              <div class="panel-header">
                <div>
                  <h2>Property listings</h2>
                  <p id="propertySubtitle">Loading property listings...</p>
                </div>
                <div class="filters" aria-label="Listing filters">
                  <button class="filter-chip active" type="button" data-property-status="PENDING_REVIEW">Pending review</button>
                  <button class="filter-chip" type="button" data-property-status="ACTIVE">Active</button>
                  <button class="filter-chip" type="button" data-property-status="BOOKED">Booked</button>
                  <button class="filter-chip" type="button" data-property-status="CHANGES_REQUESTED">Changes requested</button>
                  <button class="filter-chip" type="button" data-property-status="DRAFT">Draft</button>
                  <button class="filter-chip" type="button" data-property-status="REJECTED">Rejected</button>
                  <button class="filter-chip" type="button" data-property-status="CANCELLED">Cancelled</button>
                  <button class="filter-chip" type="button" data-property-status="ALL">All</button>
                </div>
              </div>
              <div id="propertyBanner" class="panel-banner" role="status"></div>
              <div id="propertyCardsContainer" class="cards"></div>
            </section>
          </section>

          <section id="section-messages" class="content-section">
            <section class="panel review-panel">
              <div class="panel-header">
                <div>
                  <h2>Messages</h2>
                  <p id="messagesSubtitle">Messages sent by RentEasy to users.</p>
                </div>
                <button id="refreshMessagesBtn" class="btn-secondary" type="button">Refresh messages</button>
              </div>
              <div id="messageBanner" class="panel-banner" role="status"></div>
              <div id="messagesContainer" class="cards"></div>
            </section>
          </section>
        </div>
      </div>
    </main>
  </div>

  <div id="confirmModal" class="modal" aria-hidden="true">
    <div class="modal-card" role="dialog" aria-modal="true" aria-labelledby="modalTitle">
      <h3 id="modalTitle" class="modal-title">Confirm</h3>
      <p id="modalCopy" class="modal-copy"></p>
      <textarea id="rejectReason" maxlength="500" placeholder="Reason"></textarea>
      <div id="modalError" class="modal-error" role="alert"></div>
      <div class="modal-actions">
        <button id="cancelModalBtn" class="btn-secondary" type="button">Cancel</button>
        <button id="confirmRejectBtn" class="btn-primary btn-confirm-reject" type="button">Confirm</button>
      </div>
    </div>
  </div>

  <div id="imagePreviewModal" class="modal" aria-hidden="true">
    <div class="modal-card preview" role="dialog" aria-modal="true" aria-labelledby="imagePreviewTitle">
      <div class="modal-preview-head">
        <div>
          <p class="eyebrow">Document preview</p>
          <h3 id="imagePreviewTitle" class="modal-title">Document</h3>
        </div>
        <button id="closePreviewBtn" class="modal-close" type="button" aria-label="Close image preview">
          <span aria-hidden="true">&times;</span>
        </button>
      </div>
      <div class="modal-preview-frame">
        <img id="imagePreviewImg" src="" alt="Verification document preview" />
      </div>
    </div>
  </div>

  <div id="toast" class="toast" role="status" aria-live="polite"></div>`;