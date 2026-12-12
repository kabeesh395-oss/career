import { useEffect, useRef, useState } from 'react';
import { api } from '../../api/client';
import { useAuth } from '../../context/AuthContext';

export default function LearningPage() {
  const { user } = useAuth();
  const activeUserId = useRef<string | undefined>(user?.id);
  activeUserId.current = user?.id;
  const [resources, setResources] = useState<any[]>([]);
  const [sprints, setSprints] = useState<any[]>([]);
  const [showSprintForm, setShowSprintForm] = useState(false);
  const [editingSprintId, setEditingSprintId] = useState<string | null>(null);
  const [sprintSaving, setSprintSaving] = useState(false);
  const [sprintDeleteConfirmId, setSprintDeleteConfirmId] = useState<string | null>(null);
  const [sprintForm, setSprintForm] = useState({
    title: '', goal: '', startDate: '', endDate: '', targetHours: '5', resourceIds: [] as string[]
  });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [updatingId, setUpdatingId] = useState<string | null>(null);
  const [filter, setFilter] = useState<'all' | 'in_progress' | 'completed'>('all');

  const loadResources = async (isCurrent?: () => boolean) => {
    const requestedUserId = user?.id;
    const stillCurrent = isCurrent || (() => Boolean(requestedUserId) && activeUserId.current === requestedUserId);
    setError('');
    try {
      const [data, sprintData] = await Promise.all([
        api('/learning/resources'),
        api('/learning/sprints')
      ]);
      if (stillCurrent()) {
        setResources(data.resources || []);
        setSprints(sprintData.sprints || []);
      }
    } catch (err: any) {
      if (stillCurrent()) setError(err?.message || 'Failed to load learning resources.');
    } finally {
      if (stillCurrent()) setLoading(false);
    }
  };

  useEffect(() => {
    let active = true;
    setResources([]);
    setSprints([]);
    setShowSprintForm(false);
    setEditingSprintId(null);
    setSprintDeleteConfirmId(null);
    setSprintForm({ title: '', goal: '', startDate: '', endDate: '', targetHours: '5', resourceIds: [] });
    setLoading(true);
    setError('');
    setUpdatingId(null);
    setFilter('all');
    if (!user?.id) {
      setLoading(false);
      return () => { active = false; };
    }
    void loadResources(() => active);
    return () => { active = false; };
  }, [user?.id]);

  const updateProgress = async (resourceId: string, status: string) => {
    if (!user?.id) return;
    const requestedUserId = user.id;
    const isCurrentUser = () => activeUserId.current === requestedUserId;
    setUpdatingId(resourceId);
    setError('');
    try {
      const data = await api('/learning/progress', {
        method: 'POST',
        body: JSON.stringify({ resourceId, status }),
      });
      if (isCurrentUser()) {
        setResources(prev =>
          prev.map(r =>
            r.id === resourceId
              ? { ...r, user_status: data.resource.user_status, user_progress: data.resource.user_progress }
              : r
          )
        );
        setSprints(prev => prev.map(sprint => {
          const updatedResources = sprint.resources.map((resource: any) =>
            resource.id === resourceId
              ? { ...resource, user_status: data.resource.user_status, user_progress: data.resource.user_progress }
              : resource
          );
          const completedCount = updatedResources.filter((resource: any) => resource.user_status === 'completed').length;
          const progressPercent = updatedResources.length ? Math.round(updatedResources.reduce((total: number, resource: any) => total + Number(resource.user_progress || 0), 0) / updatedResources.length) : 0;
          const today = new Date().toISOString().slice(0, 10);
          return {
            ...sprint,
            resources: updatedResources,
            completed_count: completedCount,
            progress_percent: progressPercent,
            status: progressPercent === 100 ? 'completed' : today < sprint.start_date ? 'planned' : today > sprint.end_date ? 'overdue' : 'active'
          };
        }));
      }
    } catch (err: any) {
      if (isCurrentUser()) setError(err?.message || 'Failed to update learning progress.');
    } finally {
      if (isCurrentUser()) setUpdatingId(null);
    }
  };

  const resetSprintForm = () => {
    setSprintForm({ title: '', goal: '', startDate: '', endDate: '', targetHours: '5', resourceIds: [] });
    setEditingSprintId(null);
    setShowSprintForm(false);
  };

  const saveSprint = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!user?.id) return;
    const requestedUserId = user.id;
    const isCurrentUser = () => activeUserId.current === requestedUserId;
    setError('');
    setSprintSaving(true);
    try {
      const payload = { ...sprintForm, targetHours: Number(sprintForm.targetHours) };
      const endpoint = editingSprintId ? `/learning/sprints/${encodeURIComponent(editingSprintId)}` : '/learning/sprints';
      const result = await api(endpoint, { method: editingSprintId ? 'PUT' : 'POST', body: JSON.stringify(payload) });
      if (isCurrentUser()) {
        setSprints(prev => editingSprintId
          ? prev.map(item => item.id === editingSprintId ? result.sprint : item)
          : [result.sprint, ...prev]);
        resetSprintForm();
      }
    } catch (err: any) {
      if (isCurrentUser()) setError(err?.message || 'Could not save the learning sprint.');
    } finally {
      if (isCurrentUser()) setSprintSaving(false);
    }
  };

  const editSprint = (sprint: any) => {
    setSprintForm({
      title: sprint.title, goal: sprint.goal || '', startDate: sprint.start_date,
      endDate: sprint.end_date, targetHours: String(sprint.target_hours),
      resourceIds: sprint.resources.map((resource: any) => resource.id)
    });
    setEditingSprintId(sprint.id);
    setShowSprintForm(true);
    setSprintDeleteConfirmId(null);
  };

  const deleteSprint = async (sprintId: string) => {
    if (!user?.id) return;
    const requestedUserId = user.id;
    const isCurrentUser = () => activeUserId.current === requestedUserId;
    setError('');
    try {
      await api(`/learning/sprints/${encodeURIComponent(sprintId)}`, { method: 'DELETE' });
      if (isCurrentUser()) {
        setSprints(prev => prev.filter(sprint => sprint.id !== sprintId));
        setSprintDeleteConfirmId(null);
        if (editingSprintId === sprintId) resetSprintForm();
      }
    } catch (err: any) {
      if (isCurrentUser()) setError(err?.message || 'Could not delete the learning sprint.');
    }
  };

  const toggleSprintResource = (resourceId: string, checked: boolean) => {
    setSprintForm(prev => ({
      ...prev,
      resourceIds: checked ? [...prev.resourceIds, resourceId] : prev.resourceIds.filter(id => id !== resourceId)
    }));
  };

  if (loading) return <div style={{ color: '#94a3b8', padding: 32 }}>Loading curated learning resources…</div>;

  const filteredResources = resources.filter(r => {
    if (filter === 'in_progress') return r.user_status === 'started';
    if (filter === 'completed') return r.user_status === 'completed';
    return true;
  });

  const groups: Record<string, any[]> = {};
  filteredResources.forEach(r => {
    if (!groups[r.category]) groups[r.category] = [];
    groups[r.category].push(r);
  });

  const completedCount = resources.filter(r => r.user_status === 'completed').length;
  const inProgressCount = resources.filter(r => r.user_status === 'started').length;

  return (
    <div className="animate-fade-in" style={{ display: 'flex', flexDirection: 'column', gap: 18 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 12 }}>
        <div>
          <h2 style={{ fontSize: 18, fontWeight: 700, margin: '0 0 2px' }}>Curated Technical Learning</h2>
          <p style={{ color: '#94a3b8', fontSize: 13, margin: 0 }}>
            Official documentation and engineering references with real completion tracking.
          </p>
        </div>

        <div className="segmented-tabs">
          <button
            type="button"
            onClick={() => setFilter('all')}
            className={`segmented-tab-btn ${filter === 'all' ? 'active' : ''}`}
          >
            All ({resources.length})
          </button>
          <button
            type="button"
            onClick={() => setFilter('in_progress')}
            className={`segmented-tab-btn ${filter === 'in_progress' ? 'active' : ''}`}
          >
            In Progress ({inProgressCount})
          </button>
          <button
            type="button"
            onClick={() => setFilter('completed')}
            className={`segmented-tab-btn ${filter === 'completed' ? 'active' : ''}`}
          >
            Completed ({completedCount})
          </button>
        </div>
      </div>

      {error && (
        <div
          style={{
            background: 'rgba(239,68,68,0.1)',
            border: '1px solid rgba(239,68,68,0.3)',
            borderRadius: 10,
            padding: '10px 14px',
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
            flexWrap: 'wrap',
            gap: 8,
            color: '#f87171',
            fontSize: 13,
          }}
        >
          <span>{error}</span>
          <button type="button" className="btn-secondary" style={{ fontSize: 12, padding: '4px 10px' }} onClick={() => { void loadResources(); }}>
            Retry
          </button>
        </div>
      )}

      <section className="glass-card" aria-labelledby="learning-sprints-title" style={{ padding: 18, display: 'flex', flexDirection: 'column', gap: 14 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10 }}>
          <div>
            <h3 id="learning-sprints-title" style={{ margin: 0, fontSize: 16, color: '#f8fafc' }}>Learning Sprints</h3>
            <p style={{ margin: '4px 0 0', color: '#94a3b8', fontSize: 12 }}>Create a dated plan from saved learning resources. Progress follows your actual resource completions.</p>
          </div>
          <button type="button" className="btn-primary" onClick={() => { setEditingSprintId(null); setSprintForm({ title: '', goal: '', startDate: '', endDate: '', targetHours: '5', resourceIds: [] }); setShowSprintForm(value => !value); }}>
            {showSprintForm ? 'Close Sprint Form' : 'Create Learning Sprint'}
          </button>
        </div>
        {showSprintForm && (
          <form onSubmit={saveSprint} style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 10, padding: 14, borderRadius: 10, background: 'rgba(15,23,42,0.35)' }}>
            <label style={{ display: 'grid', gap: 4, color: '#cbd5e1', fontSize: 12 }}>Sprint title
              <input required minLength={3} maxLength={100} value={sprintForm.title} onChange={e => setSprintForm(v => ({ ...v, title: e.target.value }))} placeholder="e.g. TypeScript Foundations" />
            </label>
            <label style={{ display: 'grid', gap: 4, color: '#cbd5e1', fontSize: 12 }}>Target hours
              <input required type="number" min="0.5" max="200" step="0.5" value={sprintForm.targetHours} onChange={e => setSprintForm(v => ({ ...v, targetHours: e.target.value }))} />
            </label>
            <label style={{ display: 'grid', gap: 4, color: '#cbd5e1', fontSize: 12 }}>Start date
              <input required type="date" value={sprintForm.startDate} onChange={e => setSprintForm(v => ({ ...v, startDate: e.target.value }))} />
            </label>
            <label style={{ display: 'grid', gap: 4, color: '#cbd5e1', fontSize: 12 }}>End date
              <input required type="date" min={sprintForm.startDate || undefined} value={sprintForm.endDate} onChange={e => setSprintForm(v => ({ ...v, endDate: e.target.value }))} />
            </label>
            <label style={{ display: 'grid', gap: 4, color: '#cbd5e1', fontSize: 12, gridColumn: '1 / -1' }}>Sprint goal
              <textarea rows={2} maxLength={1000} value={sprintForm.goal} onChange={e => setSprintForm(v => ({ ...v, goal: e.target.value }))} placeholder="What will you be able to build or demonstrate?" />
            </label>
            <div style={{ gridColumn: '1 / -1' }}>
              <div style={{ color: '#cbd5e1', fontSize: 12, fontWeight: 600, marginBottom: 8 }}>Resources in this sprint ({sprintForm.resourceIds.length} selected)</div>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: 8 }}>
                {resources.map(resource => (
                  <label key={resource.id} style={{ display: 'flex', alignItems: 'flex-start', gap: 8, color: '#cbd5e1', fontSize: 12 }}>
                    <input type="checkbox" checked={sprintForm.resourceIds.includes(resource.id)} disabled={!sprintForm.resourceIds.includes(resource.id) && sprintForm.resourceIds.length >= 20} onChange={e => toggleSprintResource(resource.id, e.target.checked)} />
                    <span>{resource.title}</span>
                  </label>
                ))}
              </div>
              {resources.length === 0 && <p style={{ color: '#94a3b8', fontSize: 12 }}>No learning resources are available to add to a sprint.</p>}
            </div>
            <div style={{ display: 'flex', gap: 8, gridColumn: '1 / -1' }}>
              <button type="submit" className="btn-primary" disabled={sprintSaving || sprintForm.resourceIds.length === 0}>{sprintSaving ? 'Saving…' : editingSprintId ? 'Update Sprint' : 'Save Sprint'}</button>
              <button type="button" className="btn-secondary" onClick={resetSprintForm}>Cancel</button>
            </div>
          </form>
        )}
        {sprints.length === 0 ? (
          <p style={{ margin: 0, color: '#94a3b8', fontSize: 13 }}>No learning sprints yet. Create one using resources from the catalog.</p>
        ) : (
          <div style={{ display: 'grid', gap: 10 }}>
            {sprints.map(sprint => (
              <article key={sprint.id} className="glass-card" style={{ padding: 14, display: 'grid', gap: 8 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', flexWrap: 'wrap', gap: 10 }}>
                  <div>
                    <h4 style={{ margin: 0, color: '#f8fafc', fontSize: 14 }}>{sprint.title}</h4>
                    <p style={{ margin: '4px 0', color: '#94a3b8', fontSize: 11 }}>{sprint.start_date} – {sprint.end_date} · {sprint.target_hours} target hours · {sprint.resource_count} resources</p>
                    {sprint.goal && <p style={{ margin: '4px 0', color: '#cbd5e1', fontSize: 12 }}>{sprint.goal}</p>}
                  </div>
                  <span className="badge badge-neutral">{sprint.status}</span>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                  <div role="progressbar" aria-label={`${sprint.title} completion`} aria-valuemin={0} aria-valuemax={100} aria-valuenow={sprint.progress_percent} style={{ height: 7, flex: 1, background: 'rgba(148,163,184,0.2)', borderRadius: 99, overflow: 'hidden' }}>
                    <div style={{ width: `${sprint.progress_percent}%`, height: '100%', background: '#34d399' }} />
                  </div>
                  <strong style={{ color: '#e2e8f0', fontSize: 12 }}>{sprint.progress_percent}%</strong>
                  <span style={{ color: '#94a3b8', fontSize: 11 }}>{sprint.completed_count}/{sprint.resource_count} complete</span>
                </div>
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                  {sprint.resources.map((resource: any) => <span key={resource.id} className="badge badge-neutral">{resource.title}</span>)}
                </div>
                <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
                  <button type="button" className="btn-secondary" onClick={() => editSprint(sprint)}>Edit Sprint</button>
                  {sprintDeleteConfirmId === sprint.id ? (
                    <div role="group" aria-label={`Confirm deletion of ${sprint.title}`}>
                      <button type="button" className="btn-secondary" onClick={() => deleteSprint(sprint.id)}>Confirm delete</button>
                      <button type="button" className="btn-secondary" onClick={() => setSprintDeleteConfirmId(null)}>Cancel</button>
                    </div>
                  ) : (
                    <button type="button" className="btn-secondary" onClick={() => setSprintDeleteConfirmId(sprint.id)}>Delete Sprint</button>
                  )}
                </div>
              </article>
            ))}
          </div>
        )}
      </section>

      {Object.keys(groups).length === 0 ? (
        <div className="glass-card" style={{ padding: 32, textAlign: 'center', color: '#94a3b8', fontSize: 14 }}>
          No resources match the selected filter.
        </div>
      ) : (
        Object.entries(groups).map(([category, items]) => (
          <div key={category}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 10 }}>
              <span style={{ fontSize: 15, fontWeight: 700, color: '#e2e8f0' }}>{category}</span>
              <span className="badge badge-neutral" style={{ fontSize: 10 }}>{items.length} resources</span>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
              {items.map(r => (
                <div
                  key={r.id}
                  className="glass-card"
                  style={{
                    padding: '14px 16px',
                    display: 'flex',
                    justifyContent: 'space-between',
                    alignItems: 'center',
                    flexWrap: 'wrap',
                    gap: 12,
                    border: r.user_status === 'completed' ? '1px solid rgba(16, 185, 129, 0.35)' : '1px solid rgba(51, 65, 85, 0.5)',
                  }}
                >
                  <div style={{ flex: '1 1 200px', minWidth: 0 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                      <a
                        href={r.url}
                        target="_blank"
                        rel="noopener noreferrer"
                        style={{ fontSize: 14, fontWeight: 600, color: '#f8fafc', textDecoration: 'none', wordBreak: 'break-word' }}
                      >
                        {r.title} ↗
                      </a>
                      {r.is_verified ? (
                        <span className="badge badge-success" style={{ fontSize: 10, padding: '2px 6px' }}>
                          Verified Source ✓
                        </span>
                      ) : (
                        <span className="badge badge-warning" style={{ fontSize: 10, padding: '2px 6px' }}>
                          Community
                        </span>
                      )}
                    </div>

                    <div style={{ fontSize: 12, color: '#94a3b8', marginTop: 4 }}>
                      {r.provider} · ~{r.estimated_minutes} min · {r.difficulty}
                    </div>

                    {r.skill_tags && (
                      <div style={{ display: 'flex', gap: 6, marginTop: 6, flexWrap: 'wrap' }}>
                        {r.skill_tags.split(',').slice(0, 3).map((t: string) => (
                          <span key={t.trim()} className="badge badge-neutral" style={{ fontSize: 10 }}>
                            {t.trim()}
                          </span>
                        ))}
                      </div>
                    )}
                  </div>

                  <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                    {r.user_status !== 'started' && r.user_status !== 'completed' && (
                      <button
                        type="button"
                        className="btn-secondary"
                        style={{ fontSize: 12, padding: '7px 12px', minHeight: 38 }}
                        disabled={updatingId === r.id}
                        onClick={() => updateProgress(r.id, 'started')}
                      >
                        {updatingId === r.id ? 'Saving…' : 'Start Learning'}
                      </button>
                    )}
                    {r.user_status === 'started' && (
                      <button
                        type="button"
                        className="btn-primary"
                        style={{ fontSize: 12, padding: '7px 12px', minHeight: 38 }}
                        disabled={updatingId === r.id}
                        onClick={() => updateProgress(r.id, 'completed')}
                      >
                        {updatingId === r.id ? 'Saving…' : 'Mark Complete ✓'}
                      </button>
                    )}
                    {r.user_status === 'completed' && (
                      <span className="badge badge-success" style={{ fontSize: 12, padding: '6px 12px' }}>
                        Completed ✓
                      </span>
                    )}
                  </div>
                </div>
              ))}
            </div>
          </div>
        ))
      )}
    </div>
  );
}
