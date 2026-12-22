import { execFile, spawn, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import net from 'node:net';

const SOCK_PATH = '/run/gmh-open-url.sock';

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
        const out = `${stdout || ''} ${stderr || ''}`;
        if (!err) {
          const emailMatch = out.match(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/);
          resolve({
            ok: true,
            transient: false,
            status: {
              authenticated: true,
              mode: 'oauth',
              email: emailMatch ? emailMatch[0] : 'Google 账号 (Antigravity)',
              checking: false
            }
          });
          return;
        }
        // Killed/timeout or transient spawn error vs clean exit code 1 (genuinely not signed in)
        const isTransient = Boolean(err.killed || err.signal || err.code === 'ETIMEDOUT' || err.code === 'EAGAIN');
        resolve({
          ok: false,
          transient: isTransient,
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
    this.cachedStatus = this._apiKeyStatusOrNull() || {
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

    this.cachedStatus = { ...this.cachedStatus, checking: true };
    if (!silent) {
      this.broadcast({ type: 'oauth.status', ...this.cachedStatus });
    }

    this.inflightStatusPromise = (async () => {
      try {
        // Query unmodified Antigravity CLI natively without touching credential files
        let attempt = await runAgyStatusOnce(25_000);
        if (!attempt.ok && attempt.transient) {
          // Cold proot/VPN startup may take longer on first attempt; retry once before marking logged out
          await new Promise((r) => setTimeout(r, 2500));
          attempt = await runAgyStatusOnce(25_000);
        }
        this.cachedStatus = attempt.status;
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

    // Synchronous fallback used only when a synchronous return is required; uses generous timeout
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
        return this.cachedStatus;
      }
    } catch (_) {}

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
        // Keep stdin open as a pipe so headless authorization codes (4/0...) can be written directly!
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

      proc.on('exit', async () => {
        // CRITICAL: Only clear references if this exiting process is still the active loginProc!
        if (this.loginProc === proc) {
          this.loginProc = null;
          this.loginExitPromise = null;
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

    this.cachedStatus = {
      authenticated: false,
      mode: 'none',
      email: null,
      checking: false
    };
    this.broadcast({ type: 'oauth.status', ...this.cachedStatus });
    return this.cachedStatus;
  }

  async relayManualCallback(input) {
    const trimmed = String(input || '').trim();
    if (!trimmed) {
      throw new Error('请粘贴授权码或本地回调链接');
    }

    // Mode 1: Localhost OAuth callback URL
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

    // Mode 2: Antigravity headless authorization code (e.g. "4/0Abc...") piped to running `agy login` stdin
    const activeProc = this.loginProc;
    const activeExit = this.loginExitPromise;
    if (!activeProc || activeProc.killed || !activeProc.stdin?.writable) {
      throw new Error('登录会话未处于等待状态，请先点击「登录 Google」获取新授权码再提交');
    }

    activeProc.stdin.write(trimmed + '\n');

    // Wait up to 25s for `agy login` to exchange token & fetch userinfo over VPN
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
