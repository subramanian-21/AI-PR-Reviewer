import { useMemo } from 'react';

type Line = { kind: ' ' | '+' | '-'; text: string };

/** Line-level LCS diff; falls back to "all removed / all added" for very large inputs. */
export function diffLines(a: string, b: string): Line[] {
  const A = a.split('\n');
  const B = b.split('\n');
  const n = A.length;
  const m = B.length;
  if (n * m > 4_000_000) {
    return [...A.map((text) => ({ kind: '-' as const, text })), ...B.map((text) => ({ kind: '+' as const, text }))];
  }
  const dp = Array.from({ length: n + 1 }, () => new Uint32Array(m + 1));
  for (let i = n - 1; i >= 0; i--) {
    for (let j = m - 1; j >= 0; j--) {
      dp[i][j] = A[i] === B[j] ? dp[i + 1][j + 1] + 1 : Math.max(dp[i + 1][j], dp[i][j + 1]);
    }
  }
  const out: Line[] = [];
  let i = 0;
  let j = 0;
  while (i < n && j < m) {
    if (A[i] === B[j]) {
      out.push({ kind: ' ', text: A[i] });
      i++;
      j++;
    } else if (dp[i + 1][j] >= dp[i][j + 1]) {
      out.push({ kind: '-', text: A[i++] });
    } else {
      out.push({ kind: '+', text: B[j++] });
    }
  }
  while (i < n) out.push({ kind: '-', text: A[i++] });
  while (j < m) out.push({ kind: '+', text: B[j++] });
  return out;
}

export function LineDiff({ before, after }: { before?: string | null; after?: string | null }) {
  const lines = useMemo(() => diffLines(before ?? '', after ?? ''), [before, after]);
  return (
    <div className="diff">
      {lines.map((l, idx) => (
        <div key={idx} className={l.kind === '+' ? 'add' : l.kind === '-' ? 'del' : ''}>
          {l.kind} {l.text}
        </div>
      ))}
    </div>
  );
}
