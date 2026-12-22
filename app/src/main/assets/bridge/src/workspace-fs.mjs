import fs from 'node:fs';
import path from 'node:path';

export class WorkspaceFs {
  constructor(roots) {
    this.roots = roots.map((r) => path.resolve(r));
    this.snapshots = new Map();
  }

  resolveSafePath(inputPath) {
    const resolved = path.resolve(inputPath || this.roots[0]);
    const allowed = this.roots.some((root) => resolved === root || resolved.startsWith(root + path.sep));
    if (!allowed) {
      throw new Error(`拒绝访问未授权路径: ${inputPath}`);
    }
    return resolved;
  }

  listRoots() {
    return this.roots.map((root, idx) => ({
      id: idx === 0 ? 'default' : `extra_${idx}`,
      label: idx === 0 ? 'GMH_Workspace (/workspace)' : path.basename(root),
      path: root,
      exists: fs.existsSync(root)
    }));
  }

  listDirectory(dirPath) {
    const safeDir = this.resolveSafePath(dirPath || this.roots[0]);
    if (!fs.existsSync(safeDir)) return [];
    return fs.readdirSync(safeDir, { withFileTypes: true })
      .map((entry) => {
        const full = path.join(safeDir, entry.name);
        let size = 0;
        let mtimeMs = 0;
        try {
          const stat = fs.statSync(full);
          size = stat.size;
          mtimeMs = stat.mtimeMs;
        } catch (_) {}
        return {
          name: entry.name,
          path: full,
          isDirectory: entry.isDirectory(),
          size,
          mtimeMs
        };
      })
      .sort((a, b) => Number(b.isDirectory) - Number(a.isDirectory) || a.name.localeCompare(b.name));
  }

  readFile(filePath, maxBytes = 512 * 1024) {
    const safeFile = this.resolveSafePath(filePath);
    const stat = fs.statSync(safeFile);
    if (stat.isDirectory()) throw new Error('不能将目录作为文件读取');

    const ext = path.extname(safeFile).toLowerCase();
    const isBinary = ['.png', '.jpg', '.jpeg', '.webp', '.gif', '.pdf'].includes(ext);
    if (stat.size > maxBytes && !isBinary) {
      const fd = fs.openSync(safeFile, 'r');
      const buf = Buffer.alloc(maxBytes);
      fs.readSync(fd, buf, 0, maxBytes, 0);
      fs.closeSync(fd);
      return { path: safeFile, mime: 'text/plain', truncated: true, content: buf.toString('utf8') };
    }
    if (isBinary) {
      const maxBin = 4 * 1024 * 1024;
      if (stat.size > maxBin) throw new Error('文件超过 4MB 预览限制');
      const base64 = fs.readFileSync(safeFile).toString('base64');
      const mime = ext === '.pdf' ? 'application/pdf' : `image/${ext.slice(1)}`;
      return { path: safeFile, mime, truncated: false, contentBase64: base64 };
    }
    const content = fs.readFileSync(safeFile, 'utf8');
    return { path: safeFile, mime: 'text/plain', truncated: false, content };
  }

  recordSnapshot(filePath) {
    try {
      const safeFile = this.resolveSafePath(filePath);
      if (fs.existsSync(safeFile) && !this.snapshots.has(safeFile)) {
        const stat = fs.statSync(safeFile);
        if (stat.isFile() && stat.size <= 256 * 1024) {
          this.snapshots.set(safeFile, fs.readFileSync(safeFile, 'utf8'));
        }
      }
    } catch (_) {}
  }

  computeSimpleDiff(filePath, proposedContent = null) {
    try {
      const safeFile = this.resolveSafePath(filePath);
      const before = this.snapshots.has(safeFile)
        ? this.snapshots.get(safeFile)
        : (fs.existsSync(safeFile) ? fs.readFileSync(safeFile, 'utf8') : '');
      const after = proposedContent !== null
        ? proposedContent
        : (fs.existsSync(safeFile) ? fs.readFileSync(safeFile, 'utf8') : '');
      return buildUnifiedDiff(before, after, path.basename(safeFile));
    } catch {
      return '';
    }
  }
}

export function buildUnifiedDiff(beforeText, afterText, label = 'file') {
  const a = beforeText.split('\n');
  const b = afterText.split('\n');
  const lines = [`--- a/${label}`, `+++ b/${label}`];
  const maxLen = Math.max(a.length, b.length);
  let diffLines = 0;
  for (let i = 0; i < maxLen && diffLines < 120; i++) {
    const la = a[i];
    const lb = b[i];
    if (la === lb) continue;
    if (la !== undefined) {
      lines.push(`-${la}`);
      diffLines++;
    }
    if (lb !== undefined) {
      lines.push(`+${lb}`);
      diffLines++;
    }
  }
  return diffLines === 0 ? '(无文本变更)' : lines.join('\n');
}
