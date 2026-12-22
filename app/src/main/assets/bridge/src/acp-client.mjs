import { spawn } from 'node:child_process';
import crypto from 'node:crypto';
import readline from 'node:readline';

/**
 * Manages the unmodified official Antigravity CLI (`agy acp`) child process
 * over standard ACP v1 JSON-RPC 2.0 stdio.
 * Intercepts `session/request_permission` to enforce user confirmation before destructive actions.
 */
export class AcpClient {
  constructor({ broadcast, workspaceFs, oauthBridge, cwd = '/workspace', safetyConfirm = true }) {
    this.broadcast = broadcast;
    this.workspaceFs = workspaceFs;
    this.oauthBridge = oauthBridge;
    this.cwd = cwd;
    this.safetyConfirm = safetyConfirm;

    this.proc = null;
    this.nextId = 1;
    this.pendingRpc = new Map();
    this.pendingPermissions = new Map();
    this.sessionId = null;
    this.currentModel = 'auto';
    this.isLoadingSession = false;
  }

  setSafetyConfirm(enabled) {
    this.safetyConfirm = Boolean(enabled);
    if (this.sessionId) {
      this.sendRequest('session/set_mode', {
        sessionId: this.sessionId,
        modeId: this.safetyConfirm ? 'default' : 'accept-edits'
      }).catch(() => {});
    }
  }

  async ensureStarted() {
    if (this.proc && !this.proc.killed) return;

    this.proc = spawn('agy', ['acp'], {
      cwd: this.cwd,
      env: {
        ...process.env,
        BROWSER: '/opt/gmh-bridge/bin/gmh-open-url',
        AGY_CLI_DISABLE_AUTO_UPDATE: 'true',
        NO_PROXY: '127.0.0.1,localhost,::1',
        no_proxy: '127.0.0.1,localhost,::1'
      },
      stdio: ['pipe', 'pipe', 'pipe']
    });

    const rl = readline.createInterface({ input: this.proc.stdout });
    rl.on('line', (line) => this._handleStdoutLine(line));

    this.proc.stderr.on('data', (chunk) => {
      const text = chunk.toString('utf8');
      this.broadcast({ type: 'terminal.io', stream: 'acp-log', data: text });
      if (/authentication required|not authenticated|please run.*agy login/i.test(text)) {
        this.oauthBridge.markAuthExpired();
      }
      const match = text.match(/https:\/\/accounts\.google\.com\/[^\s"'<>]+/);
      if (match) {
        this.oauthBridge.markAuthExpired();
        this.broadcast({ type: 'oauth.open_url', url: match[0] });
      }
    });

    this.proc.on('exit', (code) => {
      this.broadcast({ type: 'terminal.io', stream: 'acp-log', data: `[agy acp exited: ${code}]\n` });
      for (const [, p] of this.pendingRpc) p.reject(new Error(`ACP process exited (${code})`));
      this.pendingRpc.clear();
      this.proc = null;
      this.sessionId = null;
      this.isLoadingSession = false;
    });

    await this.sendRequest('initialize', {
      protocolVersion: 1,
      clientCapabilities: {
        fs: { readTextFile: false, writeTextFile: false }
      },
      clientInfo: { name: 'GeminiHarness', version: '1.3.7' }
    });
  }

  async _applySessionSettings() {
    if (!this.sessionId) return;
    this.setSafetyConfirm(this.safetyConfirm);
    if (this.currentModel && this.currentModel !== 'auto') {
      await this.sendRequest('session/set_model', {
        sessionId: this.sessionId,
        modelId: this.currentModel
      }).catch(() => {});
    }
  }

  async ensureSession() {
    await this.ensureStarted();
    if (!this.sessionId) {
      const res = await this.sendRequest('session/new', {
        cwd: this.cwd,
        mcpServers: []
      });
      this.sessionId = res.sessionId || res.id || 'default';
      await this._applySessionSettings();
      this.broadcast({ type: 'chat.session_active', sessionId: this.sessionId, resumed: false });
      const status = this.oauthBridge.getAuthStatus();
      if (status.authenticated) {
        this.broadcast({ type: 'oauth.status', ...status });
      }
    }
    return this.sessionId;
  }

  async loadChatSession(targetSessionId) {
    await this.ensureStarted();
    const trimmed = String(targetSessionId || '').trim();
    if (!trimmed) {
      const sid = await this.newChatSession();
      return { sessionId: sid, resumed: false };
    }
    if (this.sessionId === trimmed) {
      this.broadcast({ type: 'chat.session_active', sessionId: this.sessionId, resumed: true });
      return { sessionId: this.sessionId, resumed: true };
    }

    this.isLoadingSession = true;
    try {
      await this.sendRequest('session/load', {
        sessionId: trimmed,
        cwd: this.cwd,
        mcpServers: []
      });
      this.sessionId = trimmed;
      await this._applySessionSettings();
      this.broadcast({ type: 'chat.session_active', sessionId: this.sessionId, resumed: true });
      return { sessionId: this.sessionId, resumed: true };
    } catch {
      this.sessionId = null;
      const sid = await this.ensureSession();
      return { sessionId: sid, resumed: false };
    } finally {
      this.isLoadingSession = false;
    }
  }

  async listSessions() {
    try {
      await this.ensureStarted();
      const res = await this.sendRequest('session/list', { cwd: this.cwd });
      return Array.isArray(res?.sessions) ? res.sessions : (Array.isArray(res) ? res : []);
    } catch {
      return [];
    }
  }

  async startOAuthLogin() {
    const status = await this.oauthBridge.startCliLogin();
    if (status.authenticated) {
      this.stop();
    }
    return status;
  }

  _emitUsageIfPresent(usageObj) {
    if (!usageObj || typeof usageObj !== 'object') return;
    const inputTokens = Number(usageObj.inputTokens ?? usageObj.input_tokens ?? usageObj.promptTokens ?? 0);
    const outputTokens = Number(usageObj.outputTokens ?? usageObj.output_tokens ?? usageObj.completionTokens ?? 0);
    const totalTokens = Number(usageObj.totalTokens ?? usageObj.total_tokens ?? (inputTokens + outputTokens));
    const contextLimit = Number(usageObj.contextWindow ?? usageObj.context_window ?? usageObj.maxTokens ?? 512000);
    const instructionsTokens = Number(usageObj.instructionsTokens ?? usageObj.systemTokens ?? 0);
    if (totalTokens > 0 || inputTokens > 0) {
      this.broadcast({
        type: 'chat.usage',
        inputTokens,
        outputTokens,
        totalTokens,
        instructionsTokens,
        contextLimit: contextLimit > 0 ? contextLimit : 512000
      });
    }
  }

  async sendPrompt(text) {
    const sid = await this.ensureSession();
    const res = await this.sendRequest('session/prompt', {
      sessionId: sid,
      prompt: [{ type: 'text', text }]
    });
    if (res?.usage) {
      this._emitUsageIfPresent(res.usage);
    }
    const cached = this.oauthBridge.getCachedAuthStatus();
    this.oauthBridge.markAuthenticated(cached?.email || null);
    this.broadcast({ type: 'chat.done', stopReason: res?.stopReason || 'end_turn', sessionId: sid });
    return res;
  }

  async cancelPrompt() {
    if (!this.sessionId || !this.proc) return;
    this.sendNotification('session/cancel', { sessionId: this.sessionId });
  }

  async newChatSession() {
    this.sessionId = null;
    return await this.ensureSession();
  }

  async setModel(modelId) {
    this.currentModel = modelId || 'auto';
    if (this.sessionId && this.currentModel !== 'auto') {
      await this.sendRequest('session/set_model', {
        sessionId: this.sessionId,
        modelId: this.currentModel
      }).catch(() => {});
    }
  }

  resolvePermission(requestId, decision) {
    const entry = this.pendingPermissions.get(requestId);
    if (!entry) return false;
    this.pendingPermissions.delete(requestId);
    entry.resolve(decision);
    return true;
  }

  sendRequest(method, params) {
    return new Promise((resolve, reject) => {
      if (!this.proc || !this.proc.stdin.writable) {
        return reject(new Error('ACP process is not running'));
      }
      const id = this.nextId++;
      this.pendingRpc.set(id, { resolve, reject });
      const payload = JSON.stringify({ jsonrpc: '2.0', id, method, params });
      this.proc.stdin.write(payload + '\n');
    });
  }

  sendNotification(method, params) {
    if (!this.proc || !this.proc.stdin.writable) return;
    const payload = JSON.stringify({ jsonrpc: '2.0', method, params });
    this.proc.stdin.write(payload + '\n');
  }

  sendResponse(id, result) {
    if (!this.proc || !this.proc.stdin.writable) return;
    const payload = JSON.stringify({ jsonrpc: '2.0', id, result });
    this.proc.stdin.write(payload + '\n');
  }

  _handleStdoutLine(line) {
    const trimmed = line.trim();
    if (!trimmed.startsWith('{')) {
      const match = trimmed.match(/https:\/\/accounts\.google\.com\/[^\s"'<>]+/);
      if (match) this.broadcast({ type: 'oauth.open_url', url: match[0] });
      return;
    }

    let msg;
    try {
      msg = JSON.parse(trimmed);
    } catch {
      return;
    }

    if (msg.id !== undefined && !msg.method) {
      const pending = this.pendingRpc.get(msg.id);
      if (pending) {
        this.pendingRpc.delete(msg.id);
        if (msg.error) pending.reject(new Error(msg.error.message || JSON.stringify(msg.error)));
        else pending.resolve(msg.result);
      }
      return;
    }

    if (msg.method === 'session/request_permission' && msg.id !== undefined) {
      this._handlePermissionRequest(msg.id, msg.params || {});
      return;
    }

    if (msg.method === 'session/update' && !this.isLoadingSession) {
      this._handleSessionUpdate(msg.params || {});
    }
  }

  _extractTextContent(content) {
    if (!content) return '';
    if (typeof content === 'string') return content;
    if (Array.isArray(content)) {
      return content
        .map((item) => {
          if (typeof item === 'string') return item;
          if (item && typeof item === 'object') return item.text || item.thought || '';
          return '';
        })
        .join('');
    }
    if (typeof content === 'object') {
      return content.text || content.thought || '';
    }
    return '';
  }

  _handleSessionUpdate(params) {
    const update = params.update || params;
    const kind = update.sessionUpdate || update.type || '';

    if (update.usage) {
      this._emitUsageIfPresent(update.usage);
    }

    if (kind === 'agent_message_chunk') {
      const text = this._extractTextContent(update.content ?? update.text);
      if (text) this.broadcast({ type: 'chat.delta', channel: 'text', text });
    } else if (kind === 'agent_thought_chunk' || kind === 'thought' || kind === 'thinking') {
      const text = this._extractTextContent(update.content ?? update.thought ?? update.text);
      if (text) this.broadcast({ type: 'chat.delta', channel: 'thought', text });
    } else if (kind === 'plan' && Array.isArray(update.entries) && update.entries.length > 0) {
      const lines = update.entries
        .map((e) => {
          const mark = e.status === 'completed' ? '✓' : (e.status === 'in_progress' ? '▸' : '·');
          return `${mark} ${e.content || e.title || ''}`.trim();
        })
        .filter(Boolean);
      if (lines.length > 0) {
        this.broadcast({ type: 'chat.delta', channel: 'thought', text: `\n[计划]\n${lines.join('\n')}\n` });
      }
    } else if (kind === 'tool_call' || kind === 'tool_call_update') {
      const tc = update.toolCall || update;
      const targetPath = tc.locations?.[0]?.path || tc.rawInput?.path || tc.rawInput?.file_path || '';
      if (targetPath) this.workspaceFs.recordSnapshot(targetPath);
      this.broadcast({
        type: 'tool.status',
        toolCallId: tc.toolCallId || tc.id || crypto.randomUUID(),
        title: tc.title || tc.name || 'Tool',
        status: tc.status || 'running',
        detail: typeof tc.rawInput === 'string' ? tc.rawInput : JSON.stringify(tc.rawInput || {})
      });
    }
  }

  async _handlePermissionRequest(rpcId, params) {
    const tc = params.toolCall || {};
    const options = params.options || [];
    const allowAlwaysOpt = options.find((o) => o.kind === 'allow_always' || o.optionId?.includes('always'));
    const allowOpt = options.find((o) => o.kind === 'allow_once' || o.optionId?.includes('allow')) || options[0];
    const denyOpt = options.find((o) => o.kind === 'reject_once' || o.optionId?.includes('reject')) || options[options.length - 1];

    if (!this.safetyConfirm) {
      this.sendResponse(rpcId, {
        outcome: { outcome: 'selected', optionId: allowOpt?.optionId || 'allow_once' }
      });
      return;
    }

    const requestId = crypto.randomUUID();
    const targetPath = tc.locations?.[0]?.path || tc.rawInput?.path || tc.rawInput?.file_path || '';
    const command = tc.rawInput?.command || '';
    let diffPreview = '';
    if (targetPath && typeof tc.rawInput?.content === 'string') {
      this.workspaceFs.recordSnapshot(targetPath);
      diffPreview = this.workspaceFs.computeSimpleDiff(targetPath, tc.rawInput.content);
    } else if (Array.isArray(tc.content)) {
      const diffBlock = tc.content.find((c) => c.type === 'diff');
      if (diffBlock) {
        diffPreview = this.workspaceFs.computeSimpleDiff(diffBlock.path || targetPath, diffBlock.newText || '');
      }
    }

    this.broadcast({
      type: 'permission.request',
      requestId,
      title: tc.title || tc.kind || '高危操作确认',
      operation: tc.kind || 'modify',
      targetPath,
      command,
      diff: diffPreview
    });

    const decision = await new Promise((resolve) => {
      const timer = setTimeout(() => {
        this.pendingPermissions.delete(requestId);
        resolve('reject_once');
      }, 120_000);
      this.pendingPermissions.set(requestId, {
        resolve: (val) => {
          clearTimeout(timer);
          resolve(typeof val === 'string' ? val : (val ? 'allow_once' : 'reject_once'));
        }
      });
    });

    if (decision === 'allow_always') {
      this.setSafetyConfirm(false);
    }
    const chosen = decision === 'allow_always'
      ? (allowAlwaysOpt?.optionId || allowOpt?.optionId || 'allow_always')
      : (decision === 'allow_once'
        ? (allowOpt?.optionId || 'allow_once')
        : (denyOpt?.optionId || 'reject_once'));
    this.sendResponse(rpcId, {
      outcome: { outcome: 'selected', optionId: chosen }
    });
  }

  stop() {
    if (this.proc && !this.proc.killed) {
      this.proc.kill('SIGTERM');
      this.proc = null;
    }
  }
}
