import { useState } from 'react';
import { api } from '../../api/endpoints';
import { useAction, useLoad } from '../../components/hooks';
import { Badge, Card, Empty, Loading } from '../../components/ui';
import type { TabProps } from './types';

export function GapsTab({ detail }: TabProps) {
  const repoId = detail.repo.id;
  const gaps = useLoad(() => api.gaps(repoId), [repoId]);
  const { busy, run } = useAction();
  const [answers, setAnswers] = useState<Record<number, string>>({});
  if (!gaps.data) return <Loading error={gaps.error} />;
  if (!gaps.data.length) return <Empty>No open questions.</Empty>;

  return (
    <>
      {gaps.data.map((g) => (
        <Card key={g.id}>
          <div className="row"><b className="grow">{g.question}</b><Badge value={g.type} /> <Badge value={g.status} /></div>
          <p className="muted">{g.docPath}</p>
          {g.answer && <p>Answer: {g.answer}</p>}
          {g.status === 'OPEN' && (
            <div className="row">
              <input className="grow" placeholder="Your answer" value={answers[g.id] ?? ''} onChange={(e) => setAnswers({ ...answers, [g.id]: e.target.value })} />
              <button disabled={busy || !answers[g.id]?.trim()}
                onClick={() => run(() => api.answerGap(g.id, answers[g.id]), 'Saved. Apply answers to the docs from the draft page.').then(gaps.reload)}>
                Save answer
              </button>
              <button disabled={busy} onClick={() => run(() => api.dismissGap(g.id)).then(gaps.reload)}>Dismiss</button>
            </div>
          )}
        </Card>
      ))}
    </>
  );
}
