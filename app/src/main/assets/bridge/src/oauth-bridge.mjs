import { spawn, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import net from 'node:net';

const SOCK_PATH = '/run/gmh-open-url.sock';

export class OAuthBridge {
  constructor(broadcast) {
    this.broadcast = broadcast;
    this.server = null;
    this.loginProc = null;
    this.loginExitPromise = null;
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

  getAuthStatus() {
    const hasApiKey = Boolean(process.env.GEMINI_API_KEY && process.env.GEMINI_API_KEY.trim());
    if (hasApiKey) {
      return {
        authenticated: true,
        mode: 'api_key',
        email: 'Gemini API Key'
      };
    }

    // Query unmodified Antigravity CLI natively without touching credential files
    try {
      const res = spawnSync('agy', ['login', '--status'], {
        encoding: 'utf8',
        timeout: 8000,
        env: {
          ...process.env,
          AGY_CLI_DISABLE_AUTO_UPDATE: 'true'
        }
      });
      if (res.status === 0) {
        const out = `${res.stdout || ''} ${res.stderr || ''}`;
        const emailMatch = out.match(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/);
        return {
          authenticated: true,
          mode: 'oauth',
          email: emailMatch ? emailMatch[0] : 'Google 账号 (Antigravity)'
        };
      }
    } catch (_) {}

    return {
      authenticated: false,
      mode: 'none',
      email: null
    };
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

      proc.on('exit', () => {
        // CRITICAL: Only clear references if this exiting process is still the active loginProc!
        if (this.loginProc === proc) {
          this.loginProc = null;
          this.loginExitPromise = null;
          const status = this.getAuthStatus();
          this.broadcast({ type: 'oauth.status', ...status });
          resolve(status);
        } else {
          resolve(this.getAuthStatus());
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
        timeout: 8000,
        env: {
          ...process.env,
          AGY_CLI_DISABLE_AUTO_UPDATE: 'true'
        }
      });
    } catch (_) {}

    const status = this.getAuthStatus();
    this.broadcast({ type: 'oauth.status', ...status });
    return status;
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
      const status = this.getAuthStatus();
      this.broadcast({ type: 'oauth.status', ...status });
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
        new Promise((r) => setTimeout(r, 25000))
      ]);
    }

    const status = this.getAuthStatus();
    this.broadcast({ type: 'oauth.status', ...status });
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
