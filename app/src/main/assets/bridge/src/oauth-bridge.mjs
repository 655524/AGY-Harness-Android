import { execFile, spawn, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import net from 'node:net';

const SOCK_PATH = '/run/gmh-open-url.sock';
const AUTH_HINT_PATH = '/root/.gmh_auth_hint.json';

function readAuthHint() {
  try {
    if (!fs.existsSync(AUTH_HINT_PATH)) return null;
    const data = JSON.parse(fs.readFileSync(AUTH_HINT_PATH, 'utf8'));
    if (data && data.loggedIn === true) {
      return {
        authenticated: true,
        mode: data.mode || 'oauth',
        email: data.email || 'Google 账号 (Antigravity)',
        checking: false
      };
    }
  } catch (_) {}
  return null;
}

function writeAuthHint(status) {
  try {
    if (status && status.authenticated && status.mode !== 'api_key') {
      fs.writeFileSync(
        AUTH_HINT_PATH,
        JSON.stringify({
          loggedIn: true,
          mode: status.mode || 'oauth',
          email: status.email || 'Google 账号 (Antigravity)',
          updatedAt: Date.now()
        }),
        'utf8'
      );
    }
  } catch (_) {}
}

function clearAuthHint() {
  try {
    if (fs.existsSync(AUTH_HINT_PATH)) fs.unlinkSync(AUTH_HINT_PATH);
  } catch (_) {}
}

function runAgyStatusOnce(timeoutMs = 25_000) {
  return new Promise((resolve) => {
    execFile(
      'agy',
      ['login', '--status'],
      {
        encoding: 'utf8',
        timeout: timeoutMs,
        env: {
          ...process.env,
          AGY_CLI_DISABLE_AUTO_UPDATE: 'true',
          NO_COLOR: '1'
        }
      },
      (err, stdout, stderr) => {
        const out = `${stdout || ''} ${stderr || ''}`.trim();
        if (!err) {
          const emailMatch = out.match(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/);
          resolve({
            ok: true,
            definitiveUnauth: false,
            output: out,
            status: {
              authenticated: true,
              mode: 'oauth',
              email: emailMatch ? emailMatch[0] : 'Google 账号 (Antigravity)',
              checking: false
            }
          });
          return;
        }
        // Only treat as definitively logged out if CLI explicitly says not logged in / unauthenticated
        const lower = out.toLowerCase();
        const definitiveUnauth = !err.killed && !err.signal && (
          lower.includes('not logged in') ||
          lower.includes('not signed in') ||
          lower.includes('not authenticated') ||
          lower.includes('no active session')
        );
        resolve({
          ok: false,
          definitiveUnauth,
          output: out || err.message || '',
          status: {
            authenticated: false,
            mode: 'none',
            email: null,
            checking: false
          }
        });
      }
    );
  });
}

export class OAuthBridge {
  constructor(broadcast) {
    this.broadcast = broadcast;
    this.server = null;
    this.loginProc = null;
    this.loginExitPromise = null;
    this.inflightStatusPromise = null;
    const apiKey = this._apiKeyStatusOrNull();
    const hint = readAuthHint();
    this.cachedStatus = apiKey || hint || {
      authenticated: false,
      mode: 'none',
      email: null,
      checking: true
    };
  }

  _apiKeyStatusOrNull() {
    const hasApiKey = Boolean(process.env.GEMINI_API_KEY && process.env.GEMINI_API_KEY.trim());
    if (!hasApiKey) return null;
    return {
      authenticated: true,
      mode: 'api_key',
      email: 'Gemini API Key',
      checking: false
    };
  }

  markAuthenticated(email = null) {
    const status = {
      authenticated: true,
      mode: 'oauth',
      email: email || this.cachedStatus?.email || 'Google 账号 (Antigravity)',
      checking: false
    };
    this.cachedStatus = status;
    writeAuthHint(status);
    this.broadcast({ type: 'oauth.status', ...status });
    return status;
  }

  markAuthExpired() {
    clearAuthHint();
    this.cachedStatus = {
      authenticated: false,
      mode: 'none',
      email: null,
      checking: false
    };
    this.broadcast({ type: 'oauth.status', ...this.cachedStatus });
    return this.cachedStatus;
  }

  startUnixSocket() {
    try {
      if (fs.existsSync(SOCK_PATH)) fs.unlinkSync(SOCK_PATH);
    } catch (_) {}

    this.server = net.createServer((conn) => {
      let raw = '';
      conn.on('data', (chunk) => { raw += chunk.toString('utf8'); });
      conn.on('end', () => {
        try {
          const parsed = JSON.parse(raw.trim());
          if (typeof parsed.url === 'string' && parsed.url.startsWith('https://')) {
            this.broadcast({ type: 'oauth.open_url', url: parsed.url });
          }
        } catch (_) {}
      });
    });

    this.server.listen(SOCK_PATH, () => {
      try { fs.chmodSync(SOCK_PATH, 0o600); } catch (_) {}
    });
  }

  getCachedAuthStatus() {
    return this._apiKeyStatusOrNull() || this.cachedStatus;
  }

  async refreshAuthStatus({ silent = false } = {}) {
    const apiKeyStatus = this._apiKeyStatusOrNull();
    if (apiKeyStatus) {
      this.cachedStatus = apiKeyStatus;
      if (!silent) this.broadcast({ type: 'oauth.status', ...apiKeyStatus });
      return apiKeyStatus;
    }

    if (this.inflightStatusPromise) {
      return await this.inflightStatusPromise;
    }

    const savedHint = readAuthHint();
    // If we already have a saved login hint, keep showing authenticated while verifying in background
    if (!savedHint) {
      this.cachedStatus = { ...this.cachedStatus, checking: true };
      if (!silent) {
        this.broadcast({ type: 'oauth.status', ...this.cachedStatus });
      }
    }

    this.inflightStatusPromise = (async () => {
      try {
        let attempt = await runAgyStatusOnce(25_000);
        if (!attempt.ok && !attempt.definitiveUnauth) {
          await new Promise((r) => setTimeout(r, 2000));
          attempt = await runAgyStatusOnce(25_000);
        }

        if (attempt.ok) {
          this.cachedStatus = attempt.status;
          writeAuthHint(attempt.status);
        } else if (savedHint && !attempt.definitiveUnauth) {
          // `agy login --status` timed out or failed transiently under proot; keep saved hint
          this.cachedStatus = savedHint;
        } else if (attempt.definitiveUnauth) {
          clearAuthHint();
          this.cachedStatus = attempt.status;
        } else {
          this.cachedStatus = attempt.status;
        }

        if (!silent) {
          this.broadcast({ type: 'oauth.status', ...this.cachedStatus });
        }
        return this.cachedStatus;
      } finally {
        this.inflightStatusPromise = null;
      }
    })();

    return await this.inflightStatusPromise;
  }

  getAuthStatus() {
    const apiKeyStatus = this._apiKeyStatusOrNull();
    if (apiKeyStatus) {
      this.cachedStatus = apiKeyStatus;
      return apiKeyStatus;
    }

    try {
      const res = spawnSync('agy', ['login', '--status'], {
        encoding: 'utf8',
        timeout: 20_000,
        env: {
          ...process.env,
          AGY_CLI_DISABLE_AUTO_UPDATE: 'true',
          NO_COLOR: '1'
        }
      });
      if (res.status === 0) {
        const out = `${res.stdout || ''} ${res.stderr || ''}`;
        const emailMatch = out.match(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/);
        this.cachedStatus = {
          authenticated: true,
          mode: 'oauth',
          email: emailMatch ? emailMatch[0] : 'Google 账号 (Antigravity)',
          checking: false
        };
        writeAuthHint(this.cachedStatus);
        return this.cachedStatus;
      }
    } catch (_) {}

    const savedHint = readAuthHint();
    if (savedHint) {
      this.cachedStatus = savedHint;
      return savedHint;
    }

    this.cachedStatus = {
      authenticated: false,
      mode: 'none',
      email: null,
      checking: false
    };
    return this.cachedStatus;
  }

  async startCliLogin() {
    const prevProc = this.loginProc;
    if (prevProc && !prevProc.killed) {
      try { prevProc.kill('SIGTERM'); } catch (_) {}
    }

    let currentProc = null;
    const exitPromise = new Promise((resolve, reject) => {
      const proc = spawn('agy', ['login'], {
        cwd: '/workspace',
        env: {
          ...process.env,
          BROWSER: '/opt/gmh-bridge/bin/gmh-open-url',
          AGY_CLI_DISABLE_AUTO_UPDATE: 'true',
          NO_PROXY: '127.0.0.1,localhost,::1',
          no_proxy: '127.0.0.1,localhost,::1'
        },
        stdio: ['pipe', 'pipe', 'pipe']
      });
      currentProc = proc;
      this.loginProc = proc;

      const scanUrls = (chunk) => {
        const text = chunk.toString('utf8');
        this.broadcast({ type: 'terminal.io', stream: 'acp-log', data: text });
        const match = text.match(/https:\/\/accounts\.google\.com\/[^\s"'<>]+/);
        if (match) {
          this.broadcast({ type: 'oauth.open_url', url: match[0] });
        }
      };

      proc.stdout.on('data', scanUrls);
      proc.stderr.on('data', scanUrls);

      proc.on('error', (err) => {
        if (this.loginProc === proc) {
          this.loginProc = null;
          this.loginExitPromise = null;
        }
        reject(err);
      });

      proc.on('exit', async (code) => {
        if (this.loginProc === proc) {
          this.loginProc = null;
          this.loginExitPromise = null;
          if (code === 0) {
            this.markAuthenticated();
          }
          const status = await this.refreshAuthStatus();
          resolve(status);
        } else {
          resolve(await this.refreshAuthStatus({ silent: true }));
        }
      });
    });

    if (this.loginProc === currentProc) {
      this.loginExitPromise = exitPromise;
    }
    return await exitPromise;
  }

  logout() {
    try {
      spawnSync('agy', ['logout'], {
        encoding: 'utf8',
        timeout: 12_000,
        env: {
          ...process.env,
          AGY_CLI_DISABLE_AUTO_UPDATE: 'true'
        }
      });
    } catch (_) {}

    return this.markAuthExpired();
  }

  async relayManualCallback(input) {
    const trimmed = String(input || '').trim();
    if (!trimmed) {
      throw new Error('请粘贴授权码或本地回调链接');
    }

    if (trimmed.startsWith('http://') || trimmed.startsWith('https://')) {
      let parsed;
      try {
        parsed = new URL(trimmed);
      } catch {
        throw new Error('回调链接格式无效');
      }
      if (parsed.protocol !== 'http:' || (parsed.hostname !== 'localhost' && parsed.hostname !== '127.0.0.1')) {
        throw new Error('仅允许转发本机 localhost OAuth 回调地址');
      }
      const resp = await fetch(parsed.toString(), { method: 'GET' });
      const status = await this.refreshAuthStatus();
      return { httpStatus: resp.status, ...status };
    }

    const activeProc = this.loginProc;
    const activeExit = this.loginExitPromise;
    if (!activeProc || activeProc.killed || !activeProc.stdin?.writable) {
      throw new Error('登录会话未处于等待状态，请先点击「登录 Google」获取新授权码再提交');
    }

    activeProc.stdin.write(trimmed + '\n');

    if (activeExit) {
      await Promise.race([
        activeExit.catch(() => {}),
        new Promise((r) => setTimeout(r, 25_000))
      ]);
    }

    const status = await this.refreshAuthStatus();
    if (!status.authenticated) {
      throw new Error('授权码已提交但尚未检测到登录成功，请在「终端」页查看日志或重试');
    }
    return { submitted: true, ...status };
  }

  stop() {
    if (this.loginProc && !this.loginProc.killed) {
      try { this.loginProc.kill('SIGTERM'); } catch (_) {}
      this.loginProc = null;
      this.loginExitPromise = null;
    }
    if (this.server) {
      this.server.close();
      this.server = null;
    }
  }
}
