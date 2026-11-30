(() => {
  const TOKEN_KEY = "agentHelperJwt";
  const loginPanel = document.getElementById("login-panel");
  const sessionPanel = document.getElementById("session-panel");
  const loginErr = document.getElementById("login-err");
  const loginBtn = document.getElementById("login-btn");
  const sessionMeta = document.getElementById("session-meta");
  const agentsOut = document.getElementById("agents-out");

  function token() {
    return sessionStorage.getItem(TOKEN_KEY);
  }

  function setToken(value) {
    if (value) {
      sessionStorage.setItem(TOKEN_KEY, value);
    } else {
      sessionStorage.removeItem(TOKEN_KEY);
    }
  }

  function showSession(info) {
    loginPanel.classList.add("hidden");
    sessionPanel.classList.remove("hidden");
    const parts = [];
    if (info && info.mustChangePassword) parts.push("must change password");
    if (info && info.mustEnrollTotp) parts.push("must enroll authenticator");
    sessionMeta.textContent = parts.length
      ? "Gates pending: " + parts.join(", ") + "."
      : "Session active.";
  }

  function showLogin(message) {
    setToken(null);
    sessionPanel.classList.add("hidden");
    loginPanel.classList.remove("hidden");
    if (message) {
      loginErr.textContent = message;
      loginErr.classList.remove("hidden");
    } else {
      loginErr.classList.add("hidden");
    }
  }

  async function login() {
    loginErr.classList.add("hidden");
    loginBtn.disabled = true;
    loginBtn.textContent = "Signing in…";
    try {
      const res = await fetch("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          username: document.getElementById("user").value,
          password: document.getElementById("pass").value
        })
      });
      const body = await res.json().catch(() => ({}));
      if (!res.ok) {
        document.getElementById("pass").value = "";
        showLogin(body.error || "Invalid username or password.");
        return;
      }
      setToken(body.token);
      document.getElementById("pass").value = "";
      showSession(body);
    } catch (e) {
      showLogin("Sign-in failed. Is the helper running?");
    } finally {
      loginBtn.disabled = false;
      loginBtn.textContent = "Continue";
    }
  }

  async function probeAgents() {
    const res = await fetch("/api/agents", {
      headers: token() ? { Authorization: "Bearer " + token() } : {}
    });
    if (res.status === 401) {
      showLogin("Session expired. Sign in again.");
      return;
    }
    const text = await res.text();
    agentsOut.textContent = res.status + "\n" + text;
  }

  loginBtn.addEventListener("click", login);
  document.getElementById("pass").addEventListener("keydown", (e) => {
    if (e.key === "Enter") login();
  });
  document.getElementById("agents-btn").addEventListener("click", probeAgents);
  document.getElementById("logout-btn").addEventListener("click", () => showLogin());

  if (token()) {
    showSession({});
  }
})();
