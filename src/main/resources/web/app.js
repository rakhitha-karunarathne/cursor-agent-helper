(() => {
  const TOKEN_KEY = "agentHelperJwt";
  const MID_KEY = "agentHelperMid";
  const panels = {
    login: document.getElementById("login-panel"),
    totp: document.getElementById("totp-panel"),
    pw: document.getElementById("pw-panel"),
    enroll: document.getElementById("enroll-panel"),
    shell: document.getElementById("shell")
  };

  let removeTargetId = null;
  let maxDevices = 10;
  let agentsRefreshTimer = null;
  let agentsViewVisible = false;

  function token() { return sessionStorage.getItem(TOKEN_KEY); }
  function setToken(v) { v ? sessionStorage.setItem(TOKEN_KEY, v) : sessionStorage.removeItem(TOKEN_KEY); }
  function mid() { return sessionStorage.getItem(MID_KEY); }
  function setMid(v) { v ? sessionStorage.setItem(MID_KEY, v) : sessionStorage.removeItem(MID_KEY); }

  function show(name) {
    Object.entries(panels).forEach(([k, el]) => el.classList.toggle("hidden", k !== name));
  }

  function err(id, msg) {
    const el = document.getElementById(id);
    if (!el) return;
    if (!msg) { el.classList.add("hidden"); el.textContent = ""; return; }
    el.textContent = msg;
    el.classList.remove("hidden");
  }

  function ok(id, msg) {
    const el = document.getElementById(id);
    if (!el) return;
    if (!msg) { el.classList.add("hidden"); el.textContent = ""; return; }
    el.textContent = msg;
    el.classList.remove("hidden");
  }

  function toast(msg) {
    const el = document.getElementById("toast");
    el.textContent = msg;
    el.classList.remove("hidden");
    clearTimeout(toast._t);
    toast._t = setTimeout(() => el.classList.add("hidden"), 2800);
  }

  function logout(message) {
    setToken(null);
    setMid(null);
    show("login");
    err("login-err", message || "");
  }

  async function api(path, opts = {}) {
    const headers = Object.assign({ "Content-Type": "application/json" }, opts.headers || {});
    if (opts.auth !== false && token()) headers.Authorization = "Bearer " + token();
    const res = await fetch(path, Object.assign({}, opts, { headers }));
    const body = await res.json().catch(() => ({}));
    return { res, body };
  }

  function applySession(body) {
    if (body.token) setToken(body.token);
    if (body.mustChangePassword) { show("pw"); return; }
    if (body.mustEnrollTotp) { show("enroll"); return; }
    showShell("agents");
  }

  function showShell(view) {
    show("shell");
    const agents = document.getElementById("agents-view");
    const account = document.getElementById("account-view");
    const navAgents = document.getElementById("nav-agents");
    const navAccount = document.getElementById("nav-account");
    const isAccount = view === "account";
    agents.hidden = isAccount;
    account.hidden = !isAccount;
    navAgents.classList.toggle("active", !isAccount);
    navAccount.classList.toggle("active", isAccount);
    agentsViewVisible = !isAccount;
    if (isAccount) {
      stopAgentsRefresh();
      loadDevices();
    } else {
      loadAgents();
      startAgentsRefresh();
    }
  }

  function startAgentsRefresh() {
    stopAgentsRefresh();
    agentsRefreshTimer = setInterval(() => {
      if (agentsViewVisible && !document.hidden) loadAgents({ quiet: true });
    }, 5000);
  }

  function stopAgentsRefresh() {
    if (agentsRefreshTimer) {
      clearInterval(agentsRefreshTimer);
      agentsRefreshTimer = null;
    }
  }

  function truncatePath(path) {
    if (!path) return "—";
    if (path.length <= 48) return path;
    return "…" + path.slice(-47);
  }

  function addAgentPlaceholder() {
    toast("Add agent arrives in the next story.");
  }

  async function loadAgents(opts = {}) {
    if (!opts.quiet) err("agents-err");
    const { res, body } = await api("/api/agents");
    if (res.status === 401) { logout("Session expired. Sign in again."); return; }
    if (res.status === 403) {
      applySession({
        mustChangePassword: /password/i.test(body.error || ""),
        mustEnrollTotp: /authenticator/i.test(body.error || "")
      });
      return;
    }
    if (!res.ok) {
      err("agents-err", body.error || "Could not load agents.");
      return;
    }
    const list = body.agents || [];
    const empty = document.getElementById("agents-empty");
    const table = document.getElementById("agents-table");
    const tbody = document.getElementById("agents-body");
    if (list.length === 0) {
      empty.classList.remove("hidden");
      table.classList.add("hidden");
      tbody.innerHTML = "";
      return;
    }
    empty.classList.add("hidden");
    table.classList.remove("hidden");
    tbody.innerHTML = "";
    list.forEach((a) => {
      const tr = document.createElement("tr");
      const path = a.workDirectory || "";
      tr.innerHTML =
        "<td></td>" +
        "<td><input type=\"checkbox\" class=\"toggle\" /></td>" +
        "<td><span class=\"badge\"></span></td>" +
        "<td class=\"path\"></td>" +
        "<td></td>" +
        "<td class=\"actions\">" +
        "<button type=\"button\" disabled title=\"Coming soon\">Edit</button>" +
        "<button type=\"button\" disabled title=\"Coming soon\">Delete</button>" +
        "<button type=\"button\" disabled title=\"Coming soon\">Logs</button>" +
        "</td>";
      tr.children[0].textContent = a.name || "";
      const toggle = tr.querySelector("input.toggle");
      toggle.checked = !!a.enabled;
      toggle.addEventListener("change", () => setEnabled(a.name, toggle.checked, toggle));
      const badge = tr.querySelector(".badge");
      if (a.running) {
        badge.textContent = "Running";
        badge.classList.add("on");
      } else {
        badge.textContent = "Stopped";
        badge.classList.add("off");
      }
      const pathCell = tr.children[3];
      pathCell.textContent = truncatePath(path);
      pathCell.title = path;
      tr.children[4].textContent = a.hasApiKey ? "Yes" : "No";
      tbody.appendChild(tr);
    });
  }

  async function setEnabled(name, enabled, toggle) {
    err("agents-err");
    toggle.disabled = true;
    try {
      const { res, body } = await api("/api/agents/" + encodeURIComponent(name), {
        method: "PATCH",
        body: JSON.stringify({ enabled: !!enabled })
      });
      if (res.status === 401) { logout("Session expired. Sign in again."); return; }
      if (!res.ok) {
        toggle.checked = !enabled;
        err("agents-err", body.error || "Could not update agent.");
        return;
      }
      await loadAgents({ quiet: true });
    } catch (e) {
      toggle.checked = !enabled;
      err("agents-err", "Could not update agent.");
    } finally {
      toggle.disabled = false;
    }
  }

  async function login() {
    err("login-err");
    const btn = document.getElementById("login-btn");
    btn.disabled = true;
    btn.textContent = "Signing in…";
    try {
      const { res, body } = await api("/api/auth/login", {
        method: "POST",
        auth: false,
        body: JSON.stringify({
          username: document.getElementById("user").value,
          password: document.getElementById("pass").value
        })
      });
      document.getElementById("pass").value = "";
      if (!res.ok) {
        err("login-err", body.error || "Invalid username or password.");
        return;
      }
      if (body.requiresTotp) {
        setMid(body.midToken);
        document.getElementById("totp-code").value = "";
        show("totp");
        return;
      }
      applySession(body);
    } catch (e) {
      err("login-err", "Sign-in failed. Is the helper running?");
    } finally {
      btn.disabled = false;
      btn.textContent = "Continue";
    }
  }

  async function verifyTotp() {
    err("totp-err");
    const { res, body } = await api("/api/auth/totp/verify", {
      method: "POST",
      auth: false,
      body: JSON.stringify({ midToken: mid(), code: document.getElementById("totp-code").value })
    });
    document.getElementById("totp-code").value = "";
    if (!res.ok) {
      err("totp-err", body.error || "That code didn’t work. Try again.");
      return;
    }
    setMid(null);
    applySession(body);
  }

  async function changePassword() {
    err("pw-err");
    const { res, body } = await api("/api/auth/password", {
      method: "POST",
      body: JSON.stringify({
        newPassword: document.getElementById("pw-new").value,
        confirmPassword: document.getElementById("pw-confirm").value
      })
    });
    if (!res.ok) {
      err("pw-err", body.error || "Could not update password.");
      return;
    }
    document.getElementById("pw-new").value = "";
    document.getElementById("pw-confirm").value = "";
    applySession(body);
  }

  async function enrollStart() {
    err("enroll-err");
    const { res, body } = await api("/api/auth/totp/enroll/start", {
      method: "POST",
      body: JSON.stringify({ label: document.getElementById("enroll-label").value })
    });
    if (!res.ok) {
      err("enroll-err", body.error || "Could not start enrollment.");
      return;
    }
    document.getElementById("enroll-uri").textContent = body.otpauthUrl;
    document.getElementById("enroll-secret").textContent = body.secret;
    ["enroll-uri-label", "enroll-uri", "enroll-secret-label", "enroll-secret"].forEach((id) => {
      document.getElementById(id).classList.remove("hidden");
    });
  }

  async function enrollConfirm() {
    err("enroll-err");
    const { res, body } = await api("/api/auth/totp/enroll/confirm", {
      method: "POST",
      body: JSON.stringify({ code: document.getElementById("enroll-code").value })
    });
    document.getElementById("enroll-code").value = "";
    if (!res.ok) {
      err("enroll-err", body.error || "That code didn’t work. Try again.");
      return;
    }
    document.getElementById("enroll-uri").textContent = "";
    document.getElementById("enroll-secret").textContent = "";
    ["enroll-uri-label", "enroll-uri", "enroll-secret-label", "enroll-secret"].forEach((id) => {
      document.getElementById(id).classList.add("hidden");
    });
    applySession(body);
  }

  async function accountChangePassword() {
    err("acct-pw-err");
    ok("acct-pw-ok");
    const { res, body } = await api("/api/auth/password", {
      method: "POST",
      body: JSON.stringify({
        currentPassword: document.getElementById("acct-current").value,
        newPassword: document.getElementById("acct-new").value,
        confirmPassword: document.getElementById("acct-confirm").value
      })
    });
    if (res.status === 401) { logout("Session expired. Sign in again."); return; }
    if (!res.ok) {
      err("acct-pw-err", body.error || "Could not update password.");
      return;
    }
    if (body.token) setToken(body.token);
    document.getElementById("acct-current").value = "";
    document.getElementById("acct-new").value = "";
    document.getElementById("acct-confirm").value = "";
    toast("Password updated.");
    ok("acct-pw-ok", "Password updated.");
  }

  function formatAdded(iso) {
    if (!iso) return "—";
    const d = iso.slice(0, 10);
    return d || iso;
  }

  async function loadDevices() {
    err("acct-dev-err");
    ok("acct-dev-ok");
    err("acct-dev-banner");
    const { res, body } = await api("/api/auth/totp/devices");
    if (res.status === 401) { logout("Session expired. Sign in again."); return; }
    if (!res.ok) {
      err("acct-dev-err", body.error || "Could not load devices.");
      return;
    }
    maxDevices = body.maxDevices || 10;
    const devices = body.devices || [];
    const tbody = document.getElementById("acct-devices-body");
    tbody.innerHTML = "";
    devices.forEach((d) => {
      const tr = document.createElement("tr");
      tr.innerHTML =
        "<td></td><td class=\"path\"></td><td><button type=\"button\" class=\"danger\">Remove…</button></td>";
      tr.children[0].textContent = d.label || "Device";
      tr.children[1].textContent = formatAdded(d.createdAt);
      const btn = tr.querySelector("button");
      btn.addEventListener("click", () => openRemove(d));
      tbody.appendChild(tr);
    });
    const addBtn = document.getElementById("acct-add-btn");
    addBtn.disabled = devices.length >= maxDevices;
    addBtn.title = devices.length >= maxDevices ? "Device limit reached." : "";
    if (devices.length === 1) {
      document.getElementById("acct-dev-banner").textContent =
        "Add another device before removing this one.";
      document.getElementById("acct-dev-banner").classList.remove("hidden");
    } else {
      document.getElementById("acct-dev-banner").classList.add("hidden");
    }
  }

  function resetAddPanel() {
    document.getElementById("add-password").value = "";
    document.getElementById("add-existing-code").value = "";
    document.getElementById("add-confirm-code").value = "";
    document.getElementById("add-uri").textContent = "";
    document.getElementById("add-secret").textContent = "";
    ["add-uri-label", "add-uri", "add-secret-label", "add-secret",
      "add-confirm-label", "add-confirm-code", "add-confirm-row"].forEach((id) => {
      document.getElementById(id).classList.add("hidden");
    });
    err("add-err");
  }

  function showAddPanel(showIt) {
    document.getElementById("acct-add-panel").classList.toggle("hidden", !showIt);
    if (showIt) resetAddPanel();
  }

  async function addDeviceStart() {
    err("add-err");
    const { res, body } = await api("/api/auth/totp/enroll/start", {
      method: "POST",
      body: JSON.stringify({
        label: document.getElementById("add-label").value,
        password: document.getElementById("add-password").value,
        code: document.getElementById("add-existing-code").value
      })
    });
    if (res.status === 401 && /Session expired/i.test(body.error || "")) {
      logout("Session expired. Sign in again.");
      return;
    }
    if (!res.ok) {
      err("add-err", body.error || "Could not start enrollment.");
      return;
    }
    document.getElementById("add-uri").textContent = body.otpauthUrl;
    document.getElementById("add-secret").textContent = body.secret;
    ["add-uri-label", "add-uri", "add-secret-label", "add-secret",
      "add-confirm-label", "add-confirm-code", "add-confirm-row"].forEach((id) => {
      document.getElementById(id).classList.remove("hidden");
    });
  }

  async function addDeviceConfirm() {
    err("add-err");
    const { res, body } = await api("/api/auth/totp/enroll/confirm", {
      method: "POST",
      body: JSON.stringify({ code: document.getElementById("add-confirm-code").value })
    });
    document.getElementById("add-confirm-code").value = "";
    if (!res.ok) {
      err("add-err", body.error || "That code didn’t work. Try again.");
      return;
    }
    if (body.token) setToken(body.token);
    // Clear secrets from DOM after confirm — never re-show.
    resetAddPanel();
    showAddPanel(false);
    toast("Device added.");
    ok("acct-dev-ok", "Device added.");
    await loadDevices();
  }

  function openRemove(device) {
    removeTargetId = device.id;
    document.getElementById("remove-title").textContent = "Remove device?";
    document.getElementById("remove-lead").textContent =
      "Remove “" + (device.label || "device") + "”? Codes from that app will stop working.";
    document.getElementById("remove-password").value = "";
    document.getElementById("remove-code").value = "";
    err("remove-err");
    document.getElementById("remove-modal").classList.remove("hidden");
  }

  function closeRemove() {
    removeTargetId = null;
    document.getElementById("remove-modal").classList.add("hidden");
  }

  async function confirmRemove() {
    err("remove-err");
    if (!removeTargetId) return;
    const { res, body } = await api("/api/auth/totp/devices/" + encodeURIComponent(removeTargetId), {
      method: "DELETE",
      body: JSON.stringify({
        password: document.getElementById("remove-password").value,
        code: document.getElementById("remove-code").value
      })
    });
    if (res.status === 401 && /Session expired/i.test(body.error || "")) {
      logout("Session expired. Sign in again.");
      return;
    }
    if (!res.ok) {
      err("remove-err", body.error || "Could not remove device.");
      return;
    }
    closeRemove();
    toast("Device removed.");
    await loadDevices();
  }

  async function boot() {
    if (!token()) { show("login"); return; }
    const { res, body } = await api("/api/auth/session");
    if (!res.ok) { logout(); return; }
    if (body.mustChangePassword) { show("pw"); return; }
    if (body.mustEnrollTotp) { show("enroll"); return; }
    if (!body.gatesCleared) { show("login"); return; }
    showShell("agents");
  }

  document.getElementById("login-btn").addEventListener("click", login);
  document.getElementById("pass").addEventListener("keydown", (e) => { if (e.key === "Enter") login(); });
  document.getElementById("totp-btn").addEventListener("click", verifyTotp);
  document.getElementById("totp-back").addEventListener("click", () => logout());
  document.getElementById("pw-btn").addEventListener("click", changePassword);
  document.getElementById("pw-signout").addEventListener("click", (e) => { e.preventDefault(); logout(); });
  document.getElementById("enroll-start").addEventListener("click", enrollStart);
  document.getElementById("enroll-btn").addEventListener("click", enrollConfirm);
  document.getElementById("enroll-signout").addEventListener("click", (e) => { e.preventDefault(); logout(); });
  document.getElementById("logout-btn").addEventListener("click", () => { stopAgentsRefresh(); logout(); });
  document.getElementById("agents-refresh-btn").addEventListener("click", () => loadAgents());
  document.getElementById("agents-add-btn").addEventListener("click", addAgentPlaceholder);
  document.getElementById("agents-empty-add-btn").addEventListener("click", addAgentPlaceholder);
  document.getElementById("nav-agents").addEventListener("click", (e) => { e.preventDefault(); showShell("agents"); });
  document.getElementById("nav-account").addEventListener("click", (e) => { e.preventDefault(); showShell("account"); });
  document.addEventListener("visibilitychange", () => {
    if (document.hidden) stopAgentsRefresh();
    else if (agentsViewVisible) startAgentsRefresh();
  });
  document.getElementById("acct-pw-btn").addEventListener("click", accountChangePassword);
  document.getElementById("acct-add-btn").addEventListener("click", () => showAddPanel(true));
  document.getElementById("add-cancel-btn").addEventListener("click", () => showAddPanel(false));
  document.getElementById("add-start-btn").addEventListener("click", addDeviceStart);
  document.getElementById("add-confirm-btn").addEventListener("click", addDeviceConfirm);
  document.getElementById("remove-confirm-btn").addEventListener("click", confirmRemove);
  document.getElementById("remove-cancel-btn").addEventListener("click", closeRemove);
  boot();
})();
