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
  let highlightAgentName = null;
  let editAgentName = null;
  let editOriginalWork = null;
  let deleteAgentTarget = null;
  let logsAgentName = null;
  let logsStream = "out";
  const LOGS_TAIL = 500;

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
    showShell("agents");
  }

  function showShell(view) {
    show("shell");
    const agents = document.getElementById("agents-view");
    const addAgent = document.getElementById("add-agent-view");
    const logsView = document.getElementById("logs-view");
    const account = document.getElementById("account-view");
    const navAgents = document.getElementById("nav-agents");
    const navAccount = document.getElementById("nav-account");
    const isAccount = view === "account";
    const isAdd = view === "add";
    const isLogs = view === "logs";
    agents.hidden = isAccount || isAdd || isLogs;
    addAgent.hidden = !isAdd;
    logsView.hidden = !isLogs;
    account.hidden = !isAccount;
    navAgents.classList.toggle("active", !isAccount);
    navAccount.classList.toggle("active", isAccount);
    agentsViewVisible = !isAccount && !isAdd && !isLogs;
    if (isAccount) {
      stopAgentsRefresh();
      loadDevices();
    } else if (isAdd) {
      stopAgentsRefresh();
      resetAddAgentForm();
    } else if (isLogs) {
      stopAgentsRefresh();
      loadAgentLogs();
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

  function openAddAgent() {
    showShell("add");
  }

  function resetAddAgentForm() {
    document.getElementById("add-agent-name").value = "";
    document.getElementById("add-agent-git").value = "";
    document.getElementById("add-agent-branch").value = "";
    document.getElementById("add-agent-enabled").checked = true;
    document.getElementById("add-agent-connect").checked = false;
    document.getElementById("add-agent-key").value = "";
    err("add-agent-err");
    document.getElementById("add-agent-busy").classList.add("hidden");
    const btn = document.getElementById("add-agent-submit");
    btn.disabled = false;
    btn.textContent = "Create agent";
  }

  async function submitAddAgent() {
    err("add-agent-err");
    const busy = document.getElementById("add-agent-busy");
    const btn = document.getElementById("add-agent-submit");
    const name = document.getElementById("add-agent-name").value.trim();
    const gitUrl = document.getElementById("add-agent-git").value.trim();
    const branch = document.getElementById("add-agent-branch").value.trim();
    const apiKey = document.getElementById("add-agent-key").value;
    const enabled = document.getElementById("add-agent-enabled").checked;
    const connectWorkspace = document.getElementById("add-agent-connect").checked;
    const payload = { name, gitUrl, enabled, connectWorkspace };
    if (branch) payload.branch = branch;
    if (apiKey) payload.apiKey = apiKey;
    busy.classList.remove("hidden");
    btn.disabled = true;
    btn.textContent = "Cloning…";
    try {
      const { res, body } = await api("/api/agents", {
        method: "POST",
        body: JSON.stringify(payload)
      });
      if (res.status === 401) { logout("Session expired. Sign in again."); return; }
      if (!res.ok) {
        err("add-agent-err", body.error || "Could not create agent.");
        return;
      }
      document.getElementById("add-agent-key").value = "";
      highlightAgentName = body.name || name;
      showShell("agents");
      toast("Agent “" + (body.name || name) + "” added.");
    } catch (e) {
      err("add-agent-err", "Could not create agent.");
    } finally {
      busy.classList.add("hidden");
      btn.disabled = false;
      btn.textContent = "Create agent";
    }
  }

  async function loadAgents(opts = {}) {
    if (!opts.quiet) err("agents-err");
    const { res, body } = await api("/api/agents");
    if (res.status === 401) { logout("Session expired. Sign in again."); return; }
    if (res.status === 403) {
      applySession({ mustChangePassword: /password/i.test(body.error || "") });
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
      if (highlightAgentName && a.name === highlightAgentName) {
        tr.classList.add("highlight");
      }
      const path = a.workDirectory || "";
      tr.innerHTML =
        "<td></td>" +
        "<td><input type=\"checkbox\" class=\"toggle\" /></td>" +
        "<td><span class=\"badge\"></span></td>" +
        "<td class=\"path\"></td>" +
        "<td></td>" +
        "<td></td>" +
        "<td class=\"actions\">" +
        "<button type=\"button\" class=\"edit-btn\">Edit</button>" +
        "<button type=\"button\" class=\"delete-btn\">Delete</button>" +
        "<button type=\"button\" class=\"logs-btn\">Logs</button>" +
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
      tr.children[4].textContent = a.connectWorkspace ? "Yes" : "No";
      tr.children[5].textContent = a.hasApiKey ? "Yes" : "No";
      tr.querySelector(".edit-btn").addEventListener("click", () => openEditAgent(a));
      tr.querySelector(".delete-btn").addEventListener("click", () => openDeleteAgent(a));
      tr.querySelector(".logs-btn").addEventListener("click", () => openAgentLogs(a.name));
      tbody.appendChild(tr);
    });
    if (highlightAgentName) {
      const highlighted = highlightAgentName;
      highlightAgentName = null;
      setTimeout(() => {
        tbody.querySelectorAll("tr.highlight").forEach((row) => {
          if (row.children[0] && row.children[0].textContent === highlighted) {
            row.classList.remove("highlight");
          }
        });
      }, 4000);
    }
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

  function openEditAgent(agent) {
    editAgentName = agent.name;
    editOriginalWork = agent.workDirectory || "";
    document.getElementById("edit-agent-name").value = agent.name || "";
    document.getElementById("edit-agent-enabled").checked = !!agent.enabled;
    document.getElementById("edit-agent-connect").checked = !!agent.connectWorkspace;
    document.getElementById("edit-agent-work").value = editOriginalWork;
    document.getElementById("edit-agent-key").value = "";
    err("edit-agent-err");
    document.getElementById("edit-agent-modal").classList.remove("hidden");
  }

  function closeEditAgent() {
    editAgentName = null;
    editOriginalWork = null;
    document.getElementById("edit-agent-key").value = "";
    document.getElementById("edit-agent-modal").classList.add("hidden");
  }

  async function saveEditAgent() {
    err("edit-agent-err");
    if (!editAgentName) return;
    const workDirectory = document.getElementById("edit-agent-work").value.trim();
    const apiKey = document.getElementById("edit-agent-key").value;
    const enabled = document.getElementById("edit-agent-enabled").checked;
    const connectWorkspace = document.getElementById("edit-agent-connect").checked;
    const payload = { enabled, workDirectory, connectWorkspace };
    if (apiKey) payload.apiKey = apiKey;
    const btn = document.getElementById("edit-agent-save");
    btn.disabled = true;
    try {
      const { res, body } = await api("/api/agents/" + encodeURIComponent(editAgentName), {
        method: "PATCH",
        body: JSON.stringify(payload)
      });
      if (res.status === 401) { logout("Session expired. Sign in again."); return; }
      if (!res.ok) {
        err("edit-agent-err", body.error || "Could not update agent.");
        return;
      }
      closeEditAgent();
      toast("Agent updated.");
      await loadAgents({ quiet: true });
    } catch (e) {
      err("edit-agent-err", "Could not update agent.");
    } finally {
      btn.disabled = false;
    }
  }

  function openDeleteAgent(agent) {
    deleteAgentTarget = agent;
    document.getElementById("delete-agent-lead").textContent =
      "Remove “" + (agent.name || "") + "” from the fleet?";
    const checkoutCb = document.getElementById("delete-agent-checkout");
    const checkoutRow = document.getElementById("delete-checkout-row");
    const canDelete = !!agent.canDeleteCheckout;
    checkoutCb.checked = false;
    checkoutCb.disabled = !canDelete;
    checkoutRow.classList.toggle("disabled", !canDelete);
    checkoutRow.title = canDelete ? "" : "Checkout delete only when work directory is under checkout/";
    err("delete-agent-err");
    document.getElementById("delete-agent-modal").classList.remove("hidden");
  }

  function closeDeleteAgent() {
    deleteAgentTarget = null;
    document.getElementById("delete-agent-checkout").checked = false;
    document.getElementById("delete-agent-modal").classList.add("hidden");
  }

  async function confirmDeleteAgent() {
    err("delete-agent-err");
    if (!deleteAgentTarget) return;
    const deleteCheckout = !!document.getElementById("delete-agent-checkout").checked
      && !document.getElementById("delete-agent-checkout").disabled;
    const name = deleteAgentTarget.name;
    const btn = document.getElementById("delete-agent-confirm");
    btn.disabled = true;
    try {
      const { res, body } = await api(
        "/api/agents/" + encodeURIComponent(name) + "?deleteCheckout=" + (deleteCheckout ? "true" : "false"),
        { method: "DELETE", body: "{}" }
      );
      if (res.status === 401) { logout("Session expired. Sign in again."); return; }
      if (!res.ok) {
        err("delete-agent-err", body.error || "Could not delete agent.");
        return;
      }
      closeDeleteAgent();
      toast("Agent “" + name + "” removed.");
      await loadAgents({ quiet: true });
    } catch (e) {
      err("delete-agent-err", "Could not delete agent.");
    } finally {
      btn.disabled = false;
    }
  }

  function syncLogsStreamButtons() {
    const outBtn = document.getElementById("logs-stdout-btn");
    const errBtn = document.getElementById("logs-stderr-btn");
    const isOut = logsStream === "out";
    outBtn.classList.toggle("primary", isOut);
    errBtn.classList.toggle("primary", !isOut);
  }

  function openAgentLogs(name) {
    logsAgentName = name;
    logsStream = "out";
    document.getElementById("logs-title").textContent = "Logs — " + name;
    document.getElementById("logs-content").textContent = "";
    err("logs-err");
    syncLogsStreamButtons();
    showShell("logs");
  }

  async function loadAgentLogs() {
    if (!logsAgentName) return;
    err("logs-err");
    const q = "?stream=" + encodeURIComponent(logsStream) + "&tail=" + LOGS_TAIL;
    const { res, body } = await api(
      "/api/agents/" + encodeURIComponent(logsAgentName) + "/logs" + q
    );
    if (res.status === 401) { logout("Session expired. Sign in again."); return; }
    if (res.status === 403) {
      applySession({ mustChangePassword: /password/i.test(body.error || "") });
      return;
    }
    if (!res.ok) {
      err("logs-err", body.error || "Could not load logs.");
      return;
    }
    document.getElementById("logs-content").textContent = body.content || "";
  }

  function setLogsStream(stream) {
    if (logsStream === stream) return;
    logsStream = stream;
    syncLogsStreamButtons();
    loadAgentLogs();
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
    document.getElementById("acct-dev-banner").classList.add("hidden");
    const needExisting = devices.length >= 1;
    ["add-password", "add-existing-code"].forEach((id) => {
      const el = document.getElementById(id);
      const label = el.previousElementSibling;
      el.classList.toggle("hidden", !needExisting);
      if (label && label.tagName === "LABEL") label.classList.toggle("hidden", !needExisting);
    });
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
  document.getElementById("agents-add-btn").addEventListener("click", openAddAgent);
  document.getElementById("agents-empty-add-btn").addEventListener("click", openAddAgent);
  document.getElementById("add-agent-submit").addEventListener("click", submitAddAgent);
  document.getElementById("add-agent-cancel").addEventListener("click", () => showShell("agents"));
  document.getElementById("nav-agents").addEventListener("click", (e) => { e.preventDefault(); showShell("agents"); });
  document.getElementById("nav-account").addEventListener("click", (e) => { e.preventDefault(); showShell("account"); });
  document.getElementById("logs-stdout-btn").addEventListener("click", () => setLogsStream("out"));
  document.getElementById("logs-stderr-btn").addEventListener("click", () => setLogsStream("err"));
  document.getElementById("logs-refresh-btn").addEventListener("click", () => loadAgentLogs());
  document.getElementById("logs-back-btn").addEventListener("click", () => showShell("agents"));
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
  document.getElementById("edit-agent-save").addEventListener("click", saveEditAgent);
  document.getElementById("edit-agent-cancel").addEventListener("click", closeEditAgent);
  document.getElementById("delete-agent-confirm").addEventListener("click", confirmDeleteAgent);
  document.getElementById("delete-agent-cancel").addEventListener("click", closeDeleteAgent);
  boot();
})();
