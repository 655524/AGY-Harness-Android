import { execFile } from 'node:child_process';
import crypto from 'node:crypto';
import http from 'node:http';
import readline from 'node:readline';
import { AcpClient } from './acp-client.mjs';
import { OAuthBridge } from './oauth-bridge.mjs';
import { TerminalShell } from './terminal-shell.mjs';
import { WorkspaceFs } from './workspace-fs.mjs';
import { attachWebSocketServer } from './ws-mini.mjs';

function timingSafeEquals(a, b) {
  const ba = Buffer.from(String(a || ''), 'utf8');
  const bb = Buffer.from(String(b || ''), 'utf8');
  if (ba.length !== bb.length) return false;
  return crypto.timingSafeEqual(ba, bb);
}

async function readBootstrapConfigFromStdin() {
  const rl = readline.createInterface({ input: process.stdin });
  return await new Promise((resolve, reject) => {
    rl.once('line', (line) => {
      rl.close();
      try {
        resolve(JSON.parse(line));
      } catch (err) {
        reject(new Error(`Invalid bootstrap JSON on stdin: ${err.message}`));
      }
    });
  });
}

async function readJsonBody(req) {
  const chunks = [];
  for await (const chunk of req) chunks.push(chunk);
  const raw = Buffer.concat(chunks).toString('utf8').trim();
  return raw ? JSON.parse(raw) : {};
}

function stripAnsi(str) {
  return String(str || '').replace(/\x1B\[[0-9;]*[a-zA-Z]/g, '').trim();
}

function fetchAgyUsage() {
  return new Promise((resolve) => {
    execFile(
      'agy',
      ['usage'],
      {
        timeout: 25_000,
        env: {
          ...process.env,
          AGY_CLI_DISABLE_AUTO_UPDATE: 'true',
          NO_COLOR: '1'
        }
      },
      (err, stdout, stderr) => {
        const cleanOut = stripAnsi(stdout);
        const cleanErr = stripAnsi(stderr);
        const combined = cleanOut || cleanErr;
        if (err && !cleanOut) {
          resolve({
            ok: false,
            raw: combined,
            lines: [],
            error: cleanErr || err.message || '无法查询额度',
            fetchedAtMs: Date.now()
          });
          return;
        }
        const rawLines = combined
          .split(/\r?\n/)
          .map((l) => l.trim())
          .filter((l) => l.length > 0);
        const lines = rawLines.map((line) => {
          const pctMatch = line.match(/(\d+(?:\.\d+)?)\s*%/);
          const remainingPercent = pctMatch ? Math.max(0, Math.min(100, Number(pctMatch[1]))) : null;
          const label = line.split(/\s{2,}|\t|:/)[0]?.trim() || line;
          return { label, raw: line, remainingPercent };
        });
        resolve({
          ok: true,
          raw: combined,
          lines,
          error: null,
          fetchedAtMs: Date.now()
        });
      }
    );
  });
}

async function main() {
  const config = await readBootstrapConfigFromStdin();
  const port = Number(config.port);
  const bridgeToken = String(config.token || '');
  const roots = Array.isArray(config.roots) && config.roots.length > 0 ? config.roots : ['/workspace'];
  const safetyConfirm = config.safetyConfirm !== false;

  if (!port || bridgeToken.length < 16) {
    throw new Error('Missing valid localhost port or session token');
  }

  const clients = new Set();
  const broadcast = (payload) => {
    for (const c of clients) c.sendJson(payload);
  };

  const workspaceFs = new WorkspaceFs(roots);
  const oauthBridge = new OAuthBridge(broadcast);
  oauthBridge.startUnixSocket();

  const terminalShell = new TerminalShell(broadcast, roots[0]);
  const acpClient = new AcpClient({
    broadcast,
    workspaceFs,
    oauthBridge,
    cwd: roots[0],
    safetyConfirm
  });

  const isAuthorized = (req) => {
    const host = req.headers.host || '';
    if (host !== `127.0.0.1:${port}` && host !== `localhost:${port}`) return false;
    if (req.headers.origin) return false; // Block browser CSRF / DNS rebinding

    const authHeader = req.headers.authorization || '';
    const wsToken = req.headers['x-gmh-token'] || '';
    const candidate = authHeader.startsWith('Bearer ') ? authHeader.slice(7) : wsToken;
    return timingSafeEquals(candidate, bridgeToken);
  };

  const server = http.createServer(async (req, res) => {
    if (!isAuthorized(req)) {
      res.writeHead(403, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ error: 'Forbidden' }));
      return;
    }

    const url = new URL(req.url, `http://127.0.0.1:${port}`);
    const sendJson = (code, data) => {
      res.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify(data));
    };

    try {
      if (req.method === 'GET' && url.pathname === '/api/health') {
        return sendJson(200, { ok: true, auth: oauthBridge.getAuthStatus(), roots: workspaceFs.listRoots() });
      }
      if (req.method === 'GET' && url.pathname === '/api/auth/status') {
        return sendJson(200, oauthBridge.getAuthStatus());
      }
      if (req.method === 'GET' && url.pathname === '/api/auth/usage') {
        const usage = await fetchAgyUsage();
        return sendJson(200, usage);
      }
      if (req.method === 'GET' && url.pathname === '/api/sessions') {
        const sessions = await acpClient.listSessions();
        return sendJson(200, { sessions });
      }
      if (req.method === 'POST' && url.pathname === '/api/auth/login') {
        acpClient.startOAuthLogin().catch((e) => {
          broadcast({ type: 'chat.error', message: e.message });
        });
        return sendJson(202, { started: true });
      }
      if (req.method === 'POST' && url.pathname === '/api/auth/logout') {
        acpClient.stop();
        return sendJson(200, oauthBridge.logout());
      }
      if (req.method === 'POST' && url.pathname === '/api/auth/manual-callback') {
        const body = await readJsonBody(req);
        const result = await oauthBridge.relayManualCallback(body.callbackUrl || '');
        return sendJson(200, result);
      }
      if (req.method === 'GET' && url.pathname === '/api/workspace/roots') {
        return sendJson(200, { roots: workspaceFs.listRoots() });
      }
      if (req.method === 'GET' && url.pathname === '/api/workspace/list') {
        const target = url.searchParams.get('path') || roots[0];
        return sendJson(200, { path: target, entries: workspaceFs.listDirectory(target) });
      }
      if (req.method === 'GET' && url.pathname === '/api/workspace/read') {
        const target = url.searchParams.get('path') || '';
        return sendJson(200, workspaceFs.readFile(target));
      }
      if (req.method === 'GET' && url.pathname === '/api/workspace/diff') {
        const target = url.searchParams.get('path') || '';
        return sendJson(200, { path: target, diff: workspaceFs.computeSimpleDiff(target) });
      }
      if (req.method === 'POST' && url.pathname === '/api/settings/safety') {
        const body = await readJsonBody(req);
        acpClient.setSafetyConfirm(body.enabled !== false);
        return sendJson(200, { safetyConfirm: acpClient.safetyConfirm });
      }
      if (req.method === 'POST' && url.pathname === '/api/settings/model') {
        const body = await readJsonBody(req);
        await acpClient.setModel(body.model || 'auto');
        return sendJson(200, { model: acpClient.currentModel });
      }
      return sendJson(404, { error: 'Not Found' });
    } catch (err) {
      return sendJson(400, { error: err.message || String(err) });
    }
  });

  attachWebSocketServer(server, {
    verifyRequest: (req) => req.url === '/ws' && isAuthorized(req),
    onConnection: (ws) => {
      clients.add(ws);
      ws.sendJson({ type: 'oauth.status', ...oauthBridge.getAuthStatus() });

      ws.on('message', async (raw) => {
        let msg;
        try { msg = JSON.parse(raw); } catch { return; }

        try {
          if (msg.type === 'chat.prompt') {
            await acpClient.sendPrompt(String(msg.text || ''));
          } else if (msg.type === 'chat.cancel') {
            await acpClient.cancelPrompt();
          } else if (msg.type === 'chat.new_session') {
            const sid = await acpClient.newChatSession();
            ws.sendJson({ type: 'chat.session_reset', sessionId: sid });
          } else if (msg.type === 'chat.load_session') {
            await acpClient.loadChatSession(String(msg.sessionId || ''));
          } else if (msg.type === 'permission.decision') {
            acpClient.resolvePermission(msg.requestId, msg.decision === 'allow_once');
          } else if (msg.type === 'terminal.input') {
            terminalShell.write(String(msg.data || ''));
          } else if (msg.type === 'terminal.interrupt') {
            terminalShell.interrupt();
          }
        } catch (err) {
          ws.sendJson({ type: 'chat.error', message: err.message || String(err) });
        }
      });

      ws.on('close', () => clients.delete(ws));
    }
  });

  server.listen(port, '127.0.0.1', () => {
    process.stdout.write(`GMH_BRIDGE_READY ${port}\n`);
  });

  const shutdown = () => {
    acpClient.stop();
    terminalShell.stop();
    oauthBridge.stop();
    server.close(() => process.exit(0));
  };
  process.on('SIGTERM', shutdown);
  process.on('SIGINT', shutdown);
}

main().catch((err) => {
  process.stderr.write(`[GMH-Bridge] Fatal: ${err.stack || err.message}\n`);
  process.exit(1);
});
