import { Check, Copy, Download, FileCode2, Folder } from 'lucide-react';
import { useEffect, useState } from 'react';

interface AndroidFile {
  path: string;
  content: string;
  size: number;
}

interface AndroidPayload {
  packageName: string;
  projectName: string;
  apkBuiltInContainer: boolean;
  expectedApkPath: string;
  modelDownloadUrl: string;
  files: AndroidFile[];
}

export function AndroidExplorer() {
  const [data, setData] = useState<AndroidPayload | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [selectedPath, setSelectedPath] = useState<string>('app/src/main/java/com/sawan/cutiee/VoskWakeWordEngine.kt');
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    let active = true;
    fetch('/api/android-files')
      .then((res) => {
        if (!res.ok) throw new Error('Failed to load Android project files');
        return res.json();
      })
      .then((payload: AndroidPayload) => {
        if (!active) return;
        setData(payload);
        if (payload.files.length > 0 && !payload.files.some((f) => f.path === selectedPath)) {
          setSelectedPath(payload.files[0].path);
        }
        setLoading(false);
      })
      .catch((err) => {
        if (!active) return;
        setError(err instanceof Error ? err.message : 'Unable to load files');
        setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [selectedPath]);

  const activeFile = data?.files.find((f) => f.path === selectedPath) ?? data?.files[0] ?? null;

  const handleCopy = async () => {
    if (!activeFile) return;
    await navigator.clipboard.writeText(activeFile.content);
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1800);
  };

  if (loading) {
    return (
      <div className="rounded-2xl bg-[#141019] p-10 text-center text-sm text-[#c2b4d1]">
        Loading Android source files…
      </div>
    );
  }

  if (error || !data) {
    return (
      <div className="rounded-2xl bg-[#141019] p-10 text-center text-sm text-rose-400">
        {error ?? 'No Android source files found.'}
      </div>
    );
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-white/10 pb-4">
        <div>
          <h2 className="font-display text-xl font-bold text-white">
            Android Studio Source · {data.packageName}
          </h2>
          <p className="mt-1 text-xs text-[#b7aac4] tabular-nums">
            {data.files.length} files ready to import · Vosk 0.3.75 offline engine · Kotlin 2.0.21 + Compose
          </p>
        </div>

        <a
          href="/api/download-android-zip"
          className="inline-flex min-h-[44px] items-center gap-2 rounded-xl bg-[#ff4fa3] px-5 py-2.5 text-sm font-semibold text-[#09070b] transition-colors hover:bg-[#ff73b6] whitespace-nowrap shrink-0"
        >
          <Download className="h-4 w-4" />
          Download Android ZIP
        </a>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-[310px_1fr] items-stretch">
        {/* File List Sidebar */}
        <aside className="rounded-2xl bg-[#141019] p-3">
          <div className="mb-2 flex items-center gap-2 px-2 py-1 text-xs font-medium text-[#b7aac4]">
            <Folder className="h-3.5 w-3.5 text-[#ff8bc2]" />
            <span>{data.projectName}/</span>
          </div>
          <div className="max-h-[540px] space-y-1 overflow-y-auto pr-1">
            {data.files.map((file) => {
              const name = file.path.split('/').pop() ?? file.path;
              const folder = file.path.includes('/') ? file.path.slice(0, file.path.lastIndexOf('/')) : 'root';
              const isSelected = activeFile?.path === file.path;
              return (
                <button
                  key={file.path}
                  onClick={() => setSelectedPath(file.path)}
                  className={`flex w-full min-h-[44px] flex-col items-start rounded-xl px-3 py-2 text-left transition-colors ${
                    isSelected
                      ? 'bg-[#ff4fa3]/18 text-white'
                      : 'text-[#d4c8e0] hover:bg-white/5 hover:text-white'
                  }`}
                >
                  <span className="flex w-full items-center gap-2 text-xs font-semibold">
                    <FileCode2 className={`h-3.5 w-3.5 shrink-0 ${isSelected ? 'text-[#ff4fa3]' : 'text-[#9d8faf]'}`} />
                    <span className="truncate">{name}</span>
                  </span>
                  <span className="mt-0.5 w-full truncate pl-5 text-[11px] text-[#8d809e] tabular-nums">
                    {folder} · {(file.size / 1024).toFixed(1)} KB
                  </span>
                </button>
              );
            })}
          </div>
        </aside>

        {/* Source Viewer */}
        <section className="flex min-w-0 flex-col rounded-2xl bg-[#141019]">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/10 px-4 py-3">
            <span className="font-mono-code truncate text-xs text-[#e7dff0]">
              {activeFile?.path}
            </span>
            <button
              onClick={handleCopy}
              className="inline-flex min-h-[36px] items-center gap-1.5 rounded-lg bg-white/8 px-3 py-1.5 text-xs font-medium text-white transition-colors hover:bg-white/14 whitespace-nowrap shrink-0"
            >
              {copied ? <Check className="h-3.5 w-3.5 text-[#ff8bc2]" /> : <Copy className="h-3.5 w-3.5" />}
              {copied ? 'Copied' : 'Copy file'}
            </button>
          </div>
          <pre className="font-mono-code max-h-[540px] flex-1 overflow-auto p-4 text-xs leading-relaxed text-[#e5dcef]">
            <code>{activeFile?.content}</code>
          </pre>
        </section>
      </div>
    </div>
  );
}
