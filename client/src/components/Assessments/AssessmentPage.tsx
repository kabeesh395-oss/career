import { useEffect, useRef, useState, type FormEvent } from 'react';
import { api } from '../../api/client';
import { useAuth } from '../../context/AuthContext';

type Question = { id: string; prompt: string; options: string[] };
type Attempt = { id: string; type: string; score: number; createdAt: string; evidence: Record<string, any> };

const cardStyle = { padding: 20, display: 'flex', flexDirection: 'column' as const, gap: 14 };
const fieldStyle = { width: '100%', boxSizing: 'border-box' as const, padding: '10px 12px', borderRadius: 9, border: '1px solid rgba(148,163,184,.3)', background: 'rgba(15,23,42,.55)', color: '#e2e8f0', font: 'inherit' };

export default function AssessmentPage() {
  const { user } = useAuth();
  const activeUserId = useRef<string | undefined>(user?.id);
  activeUserId.current = user?.id;
  const [questions, setQuestions] = useState<Question[]>([]);
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [communication, setCommunication] = useState('');
  const [targetRole, setTargetRole] = useState('');
  const [jobDescription, setJobDescription] = useState('');
  const [attempts, setAttempts] = useState<Attempt[]>([]);
  const [busy, setBusy] = useState('');
  const [error, setError] = useState('');
  const [result, setResult] = useState<any>(null);

  const load = async (isCurrent: () => boolean = () => true) => {
    try {
      const [questionData, historyData] = await Promise.all([
        api('/assessments/aptitude/questions'),
        api('/assessments/history')
      ]);
      if (!isCurrent()) return;
      setQuestions(questionData.questions || []);
      setAttempts(historyData.attempts || []);
    } catch (err: any) {
      if (isCurrent()) setError(err?.message || 'Could not load assessment workspace.');
    }
  };

  useEffect(() => {
    let active = true;
    setQuestions([]);
    setAnswers({});
    setCommunication('');
    setTargetRole('');
    setJobDescription('');
    setAttempts([]);
    setBusy('');
    setError('');
    setResult(null);
    if (!user?.id) return () => { active = false; };
    void load(() => active);
    return () => { active = false; };
  }, [user?.id]);

  const submit = async (event: FormEvent, type: 'aptitude' | 'communication' | 'job-alignment') => {
    event.preventDefault();
    if (!user?.id) return;
    const requestedUserId = user.id;
    const isCurrentUser = () => activeUserId.current === requestedUserId;
    setBusy(type);
    setError('');
    setResult(null);
    try {
      const body = type === 'aptitude'
        ? { answers }
        : type === 'communication'
          ? { response: communication }
          : { targetRole, jobDescription };
      const response = await api(`/assessments/${type}`, { method: 'POST', body: JSON.stringify(body) });
      if (isCurrentUser()) {
        setResult({ type, ...response });
        if (type === 'aptitude') setAnswers({});
        if (type === 'communication') setCommunication('');
        if (type === 'job-alignment') setJobDescription('');
        await load(isCurrentUser);
      }
    } catch (err: any) {
      if (isCurrentUser()) setError(err?.message || 'Assessment could not be submitted.');
    } finally {
      if (isCurrentUser()) setBusy('');
    }
  };

  const title = (type: string) => type === 'aptitude' ? 'Aptitude' : type === 'communication' ? 'Communication' : 'Job alignment';

  return (
    <div className="animate-fade-in" style={{ display: 'flex', flexDirection: 'column', gap: 18 }}>
      <header>
        <h1 style={{ fontSize: 22, fontWeight: 700, margin: '0 0 4px' }}>Career evidence assessments</h1>
        <p style={{ color: '#94a3b8', fontSize: 13.5, margin: 0 }}>
          Complete practical exercises to add evidence to your readiness profile. Scores use the methods described below; they are not AI judgements.
        </p>
      </header>

      {error && <div role="alert" style={{ border: '1px solid rgba(248,113,113,.35)', background: 'rgba(127,29,29,.15)', borderRadius: 10, padding: 12, color: '#fca5a5' }}>{error}</div>}

      <section className="glass-card" style={cardStyle}>
        <div>
          <h2 style={{ fontSize: 17, margin: 0 }}>1. Quantitative & logical aptitude</h2>
          <p style={{ color: '#94a3b8', fontSize: 12.5, margin: '5px 0 0' }}>Five fixed questions. Each correct answer earns 20 points. The answer key is evaluated on the server.</p>
        </div>
        {questions.length === 0 ? <p style={{ color: '#94a3b8' }}>Loading questions…</p> : (
          <form onSubmit={(event) => submit(event, 'aptitude')} style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
            {questions.map((question, index) => (
              <fieldset key={question.id} style={{ border: 0, borderTop: '1px solid rgba(148,163,184,.18)', padding: '12px 0 0', margin: 0 }}>
                <legend style={{ fontWeight: 600, fontSize: 14, padding: '0 0 8px' }}>{index + 1}. {question.prompt}</legend>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit,minmax(130px,1fr))', gap: 8 }}>
                  {question.options.map(option => (
                    <label key={option} style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 13, padding: 9, borderRadius: 8, background: answers[question.id] === option ? 'rgba(59,130,246,.16)' : 'rgba(148,163,184,.06)' }}>
                      <input type="radio" name={question.id} value={option} checked={answers[question.id] === option} onChange={() => setAnswers(current => ({ ...current, [question.id]: option }))} />
                      {option}
                    </label>
                  ))}
                </div>
              </fieldset>
            ))}
            <button className="btn-primary" disabled={busy !== '' || Object.keys(answers).length !== questions.length}>{busy === 'aptitude' ? 'Scoring…' : 'Submit aptitude assessment'}</button>
          </form>
        )}
      </section>

      <section className="glass-card" style={cardStyle}>
        <div>
          <h2 style={{ fontSize: 17, margin: 0 }}>2. Communication practice</h2>
          <p style={{ color: '#94a3b8', fontSize: 12.5, margin: '5px 0 0' }}>Answer: “Describe a problem you solved in a project.” A transparent structure checklist checks length, STAR elements, ownership language and a concrete outcome. It does not judge grammar, pronunciation or meaning.</p>
        </div>
        <form onSubmit={(event) => submit(event, 'communication')} style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          <textarea value={communication} onChange={event => setCommunication(event.target.value)} minLength={40} maxLength={5000} rows={6} placeholder="Situation: … Task: … Action: … Result: …" style={fieldStyle} />
          <div style={{ color: '#94a3b8', fontSize: 11 }}>{communication.trim().split(/\s+/).filter(Boolean).length} words · 40–5,000 characters</div>
          <button className="btn-primary" disabled={busy !== '' || communication.trim().length < 40}>{busy === 'communication' ? 'Evaluating structure…' : 'Submit communication practice'}</button>
        </form>
      </section>

      <section className="glass-card" style={cardStyle}>
        <div>
          <h2 style={{ fontSize: 17, margin: 0 }}>3. Job description alignment</h2>
          <p style={{ color: '#94a3b8', fontSize: 12.5, margin: '5px 0 0' }}>Paste a real job description. Career Hub compares recognized catalogue skills with skills you have recorded. This is exact keyword overlap, not semantic matching or an ATS score.</p>
        </div>
        <form onSubmit={(event) => submit(event, 'job-alignment')} style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          <input value={targetRole} onChange={event => setTargetRole(event.target.value)} minLength={2} maxLength={120} placeholder="Target role (e.g. Junior Python Developer)" style={fieldStyle} />
          <textarea value={jobDescription} onChange={event => setJobDescription(event.target.value)} minLength={100} maxLength={12000} rows={7} placeholder="Paste the job description here (at least 100 characters)…" style={fieldStyle} />
          <button className="btn-primary" disabled={busy !== '' || targetRole.trim().length < 2 || jobDescription.trim().length < 100}>{busy === 'job-alignment' ? 'Comparing skills…' : 'Analyze job alignment'}</button>
        </form>
      </section>

      {result && (
        <section className="glass-card" aria-live="polite" style={cardStyle}>
          <h2 style={{ fontSize: 17, margin: 0 }}>Latest result: {title(result.type)}</h2>
          <div style={{ fontSize: 30, fontWeight: 800 }}>{result.score}%</div>
          {result.evidence?.correct !== undefined && <p style={{ color: '#cbd5e1', margin: 0 }}>{result.evidence.correct} of {result.evidence.total} questions correct.</p>}
          {result.evidence?.criteria && <ul style={{ margin: 0, paddingLeft: 20, color: '#cbd5e1' }}>{result.evidence.criteria.map((item: any) => <li key={item.id}>{item.passed ? '✓' : '○'} {item.label}</li>)}</ul>}
          {result.evidence?.matchedSkills && <div style={{ display: 'grid', gap: 8 }}><p style={{ margin: 0, color: '#86efac' }}>Matched: {result.evidence.matchedSkills.join(', ') || 'None'}</p><p style={{ margin: 0, color: '#fcd34d' }}>Missing: {result.evidence.missingSkills.join(', ') || 'None detected'}</p></div>}
          <p style={{ color: '#94a3b8', fontSize: 12, margin: 0 }}>Saved to your account and readiness evidence history.</p>
        </section>
      )}

      <section className="glass-card" style={cardStyle}>
        <h2 style={{ fontSize: 17, margin: 0 }}>Your recent evidence</h2>
        {attempts.length === 0 ? <p style={{ color: '#94a3b8', margin: 0 }}>No attempts recorded yet. Complete an assessment above to begin.</p> : attempts.map(attempt => (
          <div key={attempt.id} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12, borderTop: '1px solid rgba(148,163,184,.18)', paddingTop: 10 }}>
            <div><strong style={{ fontSize: 13 }}>{title(attempt.type)}</strong><div style={{ color: '#94a3b8', fontSize: 11 }}>{new Date(attempt.createdAt).toLocaleString()}</div></div>
            <strong>{attempt.score}%</strong>
          </div>
        ))}
      </section>
    </div>
  );
}
