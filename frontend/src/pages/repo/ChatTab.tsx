import { useState } from 'react';
import { api } from '../../api/endpoints';
import { useAction, useLoad } from '../../components/hooks';
import { Loading } from '../../components/ui';
import type { TabProps } from './types';

export function ChatTab({ detail }: TabProps) {
  const repoId = detail.repo.id;
  const history = useLoad(() => api.chatHistory(repoId), [repoId]);
  const { busy, run } = useAction();
  const [question, setQuestion] = useState('');
  if (!history.data) return <Loading error={history.error} />;

  const ask = async () => {
    if (!question.trim()) return;
    const answer = await run(() => api.chat(repoId, question));
    if (answer) { setQuestion(''); history.reload(); }
  };

  return (
    <>
      <div className="card chat">
        {history.data.length ? history.data.map((m) => (
          <div key={m.id} className={`msg ${m.role}`}>
            {m.role === 'USER' ? 'You' : 'AI'}: <span style={{ whiteSpace: 'pre-wrap' }}>{m.content}</span>
          </div>
        )) : <span className="muted">Ask anything about this repo's design docs.</span>}
        {busy && <div className="msg muted">Thinking…</div>}
      </div>
      <div className="row">
        <input className="grow" placeholder="e.g. How does payment call the order service?" value={question}
          onChange={(e) => setQuestion(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter') void ask(); }} />
        <button className="primary" disabled={busy} onClick={ask}>Ask</button>
      </div>
    </>
  );
}
