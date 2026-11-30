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

  function token() { return sessionStorage.getItem(TOKEN_KEY); }
  function setToken(v) { v ? sessionStorage.setItem(TOKEN_KEY, v) : sessionStorage.removeItem(TOKEN_KEY); }
  function mid() { return sessionStorage.getItem(MID_KEY); }
  function setMid(v) { v ? sessionStorage.setItem(MID_KEY, v) : sessionStorage.removeItem(MID_KEY); }

  function show(name) {
    Object.entries(panels).forEach(([k, el]) => el.classList.toggle("hidden", k !== name));
  }

  function err(id, msg) {
    const el = document.getElementById(id);
    if (!msg) { el.classList.add("hidden"); return; }
    el.textContent = msg;
    el.classList.remove("hidden");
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
    show("shell");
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

  async function probeAgents() {
    const { res, body } = await api("/api/agents");
    if (res.status === 401) { logout("Session expired. Sign in again."); return; }
    if (res.status === 403) {
      applySession({
        mustChangePassword: /password/i.test(body.error || ""),
        mustEnrollTotp: /authenticator/i.test(body.error || "")
      });
      return;
    }
    document.getElementById("agents-out").textContent = res.status + "\n" + JSON.stringify(body, null, 2);
  }

  async function boot() {
    if (!token()) { show("login"); return; }
    const { res, body } = await api("/api/auth/session");
    if (!res.ok) { logout(); return; }
    if (body.mustChangePassword) { show("pw"); return; }
    if (body.mustEnrollTotp) { show("enroll"); return; }
    if (!body.gatesCleared) { show("login"); return; }
    show("shell");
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
  document.getElementById("logout-btn").addEventListener("click", () => logout());
  document.getElementById("agents-btn").addEventListener("click", probeAgents);
  boot();
})();
