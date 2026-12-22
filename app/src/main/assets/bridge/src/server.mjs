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

function execAgy(args, timeout = 25_000) {
  return new Promise((resolve) => {
    execFile(
      'agy',
      args,
      {
        timeout,
        env: {
          ...process.env,
          AGY_CLI_DISABLE_AUTO_UPDATE: 'true',
          NO_COLOR: '1'
        }
      },
      (err, stdout, stderr) => {
        resolve({
          ok: !err,
          stdout: stripAnsi(stdout),
          stderr: stripAnsi(stderr),
          error: err ? (stripAnsi(stderr) || err.message) : null
        });
      }
    );
  });
}

function formatResetCountdown(rawReset) {
  if (!rawReset) return '';
  const s = String(rawReset).trim();
  if (!s) return '';
  if (/^resets?\s+in/i.test(s)) return s;
  const ts = Date.parse(s);
  if (!Number.isNaN(ts)) {
    const diffMs = ts - Date.now();
    if (diffMs <= 0) return 'Resets soon';
    const totalMin = Math.floor(diffMs / 60_000);
    const days = Math.floor(totalMin / 1440);
    const hours = Math.floor((totalMin % 1440) / 60);
    const mins = totalMin % 60;
    if (days > 0) return hours > 0 ? `Resets in ${days}d ${hours}h` : `Resets in ${days}d`;
    if (hours > 0) return mins > 0 ? `Resets in ${hours}h ${mins}m` : `Resets in ${hours}h`;
    return `Resets in ${Math.max(1, mins)}m`;
  }
  return s.startsWith('Resets') ? s : `Resets ${s}`;
}

function normalizePercent(val) {
  if (val === null || val === undefined) return null;
  const n = Number(val);
  if (Number.isNaN(n)) return null;
  // Handle 0..1 fractions vs 0..100 percentages
  if (n > 0 && n <= 1 && String(val).includes('.')) {
    return Math.round(n * 100);
  }
  return Math.max(0, Math.min(100, Math.round(n)));
}

function extractGroupsFromJson(parsed) {
  const groupsMap = new Map();
  const addItem = (groupName, label, remainingPercent, resetText) => {
    const g = groupName || 'Gemini Models';
    if (!groupsMap.has(g)) groupsMap.set(g, []);
    groupsMap.get(g).push({
      label: label || 'Quota limit',
      remainingPercent,
      resetText: formatResetCountdown(resetText)
    });
  };

  const list = Array.isArray(parsed)
    ? parsed
    : (parsed?.quotas || parsed?.groups || parsed?.models || parsed?.limits || parsed?.items || []);

  if (Array.isArray(list)) {
    for (const entry of list) {
      if (!entry || typeof entry !== 'object') continue;
      const groupName = entry.group || entry.modelGroup || entry.name || entry.label || entry.model || 'Gemini Models';
      if (Array.isArray(entry.limits || entry.windows || entry.quotas)) {
        const sub = entry.limits || entry.windows || entry.quotas;
        for (const item of sub) {
          const pct = normalizePercent(
            item.remainingPercent ?? item.remaining_percent ?? item.remainingFraction ?? item.remaining ?? item.percentLeft
          );
          const lbl = item.label || item.window || item.type || item.name || 'Limit';
          const rst = item.resetIn || item.resetsIn || item.resetAt || item.resetTime || item.reset_at || '';
          addItem(groupName, lbl, pct, rst);
        }
      } else {
        const pct = normalizePercent(
          entry.remainingPercent ?? entry.remaining_percent ?? entry.remainingFraction ?? entry.remaining ?? entry.percentLeft
        );
        const lbl = entry.window || entry.limitType || entry.limit || entry.type || 'Limit';
        const rst = entry.resetIn || entry.resetsIn || entry.resetAt || entry.resetTime || entry.reset_at || '';
        if (pct !== null || rst) {
          addItem(groupName, lbl, pct, rst);
        }
      }
    }
  }

  return Array.from(groupsMap.entries()).map(([name, limits]) => ({ name, limits }));
}

function extractGroupsFromText(cleanText) {
  const rawLines = cleanText
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l.length > 0);

  const groupsMap = new Map();
  let currentGroup = 'Gemini Models';

  for (const line of rawLines) {
    const pctMatch = line.match(/(\d+(?:\.\d+)?)\s*%/);
    if (!pctMatch) {
      // Potential group header line
      if (/gemini|claude|gpt|model|pro|flash|credit/i.test(line) && line.length < 48) {
        currentGroup = line.replace(/:$/, '').trim();
      }
      continue;
    }

    const pct = Math.max(0, Math.min(100, Math.round(Number(pctMatch[1]))));
    let groupName = currentGroup;
    if (/claude|gpt|third[- ]party/i.test(line)) {
      groupName = 'Claude and GPT models';
    } else if (/gemini/i.test(line)) {
      groupName = 'Gemini Models';
    }

    let limitLabel = 'Quota limit';
    if (/weekly|7d|week/i.test(line)) limitLabel = 'Weekly limit';
    else if (/5h|5-hour|5 hour|five[- ]hour/i.test(line)) limitLabel = '5h limit';
    else if (/daily|24h|day/i.test(line)) limitLabel = 'Daily limit';
    else {
      const prefix = line.split(/\s{2,}|\t|:/)[0]?.trim();
      if (prefix && prefix.length < 36) limitLabel = prefix;
    }

    let resetText = '';
    const resetMatch = line.match(/(resets?\s+(?:in\s+)?[^,|)\]]+)/i);
    if (resetMatch) {
      resetText = formatResetCountdown(resetMatch[1].trim());
    } else {
      const isoMatch = line.match(/\d{4}-\d{2}-\d{2}[T ]\d{2}:\d{2}(?::\d{2})?(?:Z|[+-]\d{2}:?\d{2})?/);
      if (isoMatch) resetText = formatResetCountdown(isoMatch[0]);
    }

    if (!groupsMap.has(groupName)) groupsMap.set(groupName, []);
    groupsMap.get(groupName).push({
      label: limitLabel,
      remainingPercent: pct,
      resetText
    });
  }

  return {
    rawLines,
    groups: Array.from(groupsMap.entries()).map(([name, limits]) => ({ name, limits }))
  };
}

async function fetchAgyUsage() {
  // Try JSON output first for structured quota buckets
  const jsonRes = await execAgy(['usage', '--json']);
  if (jsonRes.ok && jsonRes.stdout) {
    try {
      const parsed = JSON.parse(jsonRes.stdout);
      const groups = extractGroupsFromJson(parsed);
      if (groups.length > 0) {
        const lines = groups.flatMap((g) =>
          g.limits.map((l) => ({
            label: `${g.name} · ${l.label}`,
            raw: `${g.name} — ${l.label}: ${l.remainingPercent ?? '?'}% left${l.resetText ? ` (${l.resetText})` : ''}`,
            remainingPercent: l.remainingPercent
          }))
        );
        return {
          ok: true,
          raw: jsonRes.stdout,
          lines,
          groups,
          error: null,
          fetchedAtMs: Date.now()
        };
      }
    } catch {
      // Fall through to plain-text agy usage
    }
  }

  // Fallback to plain-text `agy usage`
  const textRes = await execAgy(['usage']);
  const combined = textRes.stdout || textRes.stderr;
  if (!textRes.ok && !textRes.stdout) {
    return {
      ok: false,
      raw: combined,
      lines: [],
      groups: [],
      error: textRes.error || '无法查询额度',
      fetchedAtMs: Date.now()
    };
  }

  const { rawLines, groups } = extractGroupsFromText(combined);
  const lines = rawLines.map((line) => {
    const pctMatch = line.match(/(\d+(?:\.\d+)?)\s*%/);
    const remainingPercent = pctMatch ? Math.max(0, Math.min(100, Number(pctMatch[1]))) : null;
    const label = line.split(/\s{2,}|\t|:/)[0]?.trim() || line;
    return { label, raw: line, remainingPercent };
  });

  return {
    ok: true,
    raw: combined,
    lines,
    groups,
    error: null,
    fetchedAtMs: Date.now()
  };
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
  // Warm up saved login status asynchronously right on container boot
  oauthBridge.refreshAuthStatus().catch(() => {});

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
        return sendJson(200, { ok: true, auth: oauthBridge.getCachedAuthStatus(), roots: workspaceFs.listRoots() });
      }
      if (req.method === 'GET' && url.pathname === '/api/auth/status') {
        return sendJson(200, await oauthBridge.refreshAuthStatus());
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
      const cached = oauthBridge.getCachedAuthStatus();
      ws.sendJson({ type: 'oauth.status', ...cached });
      if (!cached.authenticated && !cached.checking) {
        oauthBridge.refreshAuthStatus().catch(() => {});
      }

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
