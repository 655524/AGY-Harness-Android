import { spawn } from 'node:child_process';

export class TerminalShell {
  constructor(broadcast, cwd = '/workspace') {
    this.broadcast = broadcast;
    this.cwd = cwd;
    this.proc = null;
  }

  ensureStarted() {
    if (this.proc && !this.proc.killed) return;
    this.proc = spawn('/bin/bash', ['-i'], {
      cwd: this.cwd,
      env: {
        ...process.env,
        TERM: 'dumb',
        PS1: 'gmh:\w\$ '
      },
      stdio: ['pipe', 'pipe', 'pipe']
    });

    this.proc.stdout.on('data', (chunk) => {
      this.broadcast({ type: 'terminal.io', stream: 'stdout', data: chunk.toString('utf8') });
    });
    this.proc.stderr.on('data', (chunk) => {
      this.broadcast({ type: 'terminal.io', stream: 'stderr', data: chunk.toString('utf8') });
    });
    this.proc.on('exit', (code) => {
      this.broadcast({ type: 'terminal.io', stream: 'system', data: `\n[Shell exited with code ${code}]\n` });
      this.proc = null;
    });
  }

  write(input) {
    this.ensureStarted();
    if (this.proc && this.proc.stdin.writable) {
      this.proc.stdin.write(input);
    }
  }

  interrupt() {
    if (this.proc && !this.proc.killed) {
      this.proc.kill('SIGINT');
    }
  }

  stop() {
    if (this.proc && !this.proc.killed) {
      this.proc.kill('SIGTERM');
      this.proc = null;
    }
  }
}
