import { useEffect, useState } from 'react';
import { api } from '../../api/client';
import { useAuth } from '../../context/AuthContext';

export default function AnalyticsPage() {
  const [analytics, setAnalytics] = useState<any>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [reloadKey, setReloadKey] = useState(0);
  const { user } = useAuth();

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError('');
    setAnalytics(null);
    api('/analytics/dashboard')
      .then(data => {
        if (!cancelled) setAnalytics(data.analytics || null);
      })
      .catch((err: any) => {
        if (!cancelled) setError(err.message || 'Failed to load career analytics.');
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => { cancelled = true; };
  }, [user?.id, reloadKey]);

  const loadAnalytics = () => setReloadKey(value => value + 1);

  if (loading) {
    return <div style={{ color: '#94a3b8', padding: 40 }}>Loading saved career analytics…</div>;
  }

  const hasAnyData = analytics?.hasSufficientData;

  if (error && !analytics) {
    return (
      <div role="alert" style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', minHeight: 320, gap: 12, padding: 24, textAlign: 'center' }}>
        <h2 style={{ color: '#f8fafc', fontSize: 18, margin: 0 }}>Analytics unavailable</h2>
        <p style={{ color: '#94a3b8', fontSize: 14, maxWidth: 420, margin: 0 }}>{error}</p>
        <button type="button" onClick={loadAnalytics} style={{ marginTop: 8, padding: '8px 14px', borderRadius: 8, border: '1px solid currentColor', background: 'transparent', color: '#cbd5e1', cursor: 'pointer' }}>Retry analytics</button>
      </div>
    );
  }

  return (
    <div className="animate-fade-in" style={{ display: 'flex', flexDirection: 'column', gap: 24 }}>
      {/* Page Header */}
      <div>
        <h1 style={{ fontSize: 24, fontWeight: 700, marginBottom: 4, color: '#f8fafc' }}>
          Career Activity & Progress
        </h1>
        <p style={{ color: '#94a3b8', fontSize: 14 }}>
          Progress summaries are calculated from your saved profile, learning, roadmap, project, interview and resume records. Activity events are informational, not a security audit log.
        </p>
      </div>

      {error && (
        <div role="alert" style={{ background: 'rgba(239,68,68,0.1)', border: '1px solid rgba(239,68,68,0.3)', borderRadius: 10, padding: '12px 16px', color: '#f87171', fontSize: 13 }}>
          <p style={{ margin: 0 }}>{error}</p>
          <button type="button" onClick={loadAnalytics} style={{ marginTop: 10, padding: '6px 10px', borderRadius: 6, border: '1px solid currentColor', background: 'transparent', color: 'inherit', cursor: 'pointer' }}>Retry analytics</button>
        </div>
      )}

      {/* Telemetry Status & Verification Banner */}
      <div className="glass-card" style={{ padding: 24 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 16 }}>
          <div>
            <div style={{ fontSize: 12, color: '#94a3b8', fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.05em', marginBottom: 4 }}>
              Career Activity
            </div>
            <div style={{ display: 'flex', alignItems: 'baseline', gap: 10 }}>
              <span style={{ fontSize: 32, fontWeight: 800, color: hasAnyData ? '#34d399' : '#94a3b8' }}>
                {hasAnyData ? 'Career Records Available' : 'No Career Records Yet'}
              </span>
              <span className={`badge ${hasAnyData ? 'badge-success' : 'badge-neutral'}`}>
                {`${analytics?.activityEventCount || 0} Telemetry Events`}
              </span>
            </div>
            <p style={{ color: '#94a3b8', fontSize: 12.5, marginTop: 6, maxWidth: 650 }}>
              {hasAnyData
                ? `Saved career records are available for progress summaries. The event feed below shows recent application activity; it is not a security audit log.`
                : 'No saved career records were found. Add a skill, resume analysis, project, roadmap task, learning record, or completed interview to populate progress summaries.'}
            </p>
          </div>

          <div style={{ display: 'flex', gap: 16, alignItems: 'center' }}>
            <div style={{ textAlign: 'center', background: 'rgba(15, 23, 42, 0.6)', padding: '10px 16px', borderRadius: 8, border: '1px solid rgba(51, 65, 85, 0.5)' }}>
              <div style={{ fontSize: 20, fontWeight: 700, color: '#38bdf8' }}>{analytics?.recentActivity?.length || 0}</div>
              <div style={{ fontSize: 11, color: '#94a3b8' }}>Recent events</div>
            </div>
            <div style={{ textAlign: 'center', background: 'rgba(15, 23, 42, 0.6)', padding: '10px 16px', borderRadius: 8, border: '1px solid rgba(51, 65, 85, 0.5)' }}>
              <div style={{ fontSize: 20, fontWeight: 700, color: '#10b981' }}>{hasAnyData ? 'Available' : 'No records'}</div>
              <div style={{ fontSize: 11, color: '#94a3b8' }}>Activity Data</div>
            </div>
          </div>
        </div>
      </div>

      {/* Six saved-data pillars: Resume, Skills, Roadmap, Interviews, Learning, Projects */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: 16 }}>
        {/* 1. Resume Pillar */}
        <div className="glass-card" style={{ padding: 20 }}>
          <div style={{ fontSize: 12, color: '#94a3b8', fontWeight: 600, textTransform: 'uppercase', marginBottom: 6 }}>
            Resume Practice Indicator
          </div>
          {analytics?.resume?.hasData ? (
            <div>
              <div style={{ fontSize: 28, fontWeight: 700, color: '#3b82f6', marginBottom: 2 }}>
                {analytics.resume.overallScore}%
              </div>
              <div style={{ fontSize: 12, color: '#cbd5e1' }}>
                Deterministic resume indicator · {analytics.resume.totalUploaded} uploaded
              </div>
              <div style={{ fontSize: 11, color: '#64748b', marginTop: 8 }}>
                Heuristic components: impact {analytics.resume.impactScore}% · length {analytics.resume.brevityScore}%
              </div>
            </div>
          ) : (
            <div style={{ padding: '8px 0', color: '#64748b', fontSize: 13 }}>
              No data yet
              <div style={{ fontSize: 11, color: '#94a3b8', marginTop: 4 }}>
                Upload a resume to see a structural practice indicator.
              </div>
            </div>
          )}
        </div>

        {/* 2. Skill Progress */}
        <div className="glass-card" style={{ padding: 20 }}>
          <div style={{ fontSize: 12, color: '#94a3b8', fontWeight: 600, textTransform: 'uppercase', marginBottom: 6 }}>
            Skill Matrix
          </div>
          {analytics?.skills?.hasData ? (
            <div>
              <div style={{ display: 'flex', alignItems: 'baseline', gap: 8, marginBottom: 2 }}>
                <span style={{ fontSize: 28, fontWeight: 700, color: '#8b5cf6' }}>
                  {analytics.skills.acquired}
                </span>
                <span style={{ fontSize: 13, color: '#f59e0b' }}>
                  / {analytics.skills.gapsIdentified} gaps
                </span>
              </div>
              <div style={{ fontSize: 12, color: '#cbd5e1' }}>
                Acquired competencies
              </div>
              <div style={{ fontSize: 11, color: '#64748b', marginTop: 8 }}>
                Compared against target industry role.
              </div>
            </div>
          ) : (
            <div style={{ padding: '8px 0', color: '#64748b', fontSize: 13 }}>
              No data yet
              <div style={{ fontSize: 11, color: '#94a3b8', marginTop: 4 }}>
                Set your target role in Profile to evaluate skills.
              </div>
            </div>
          )}
        </div>

        {/* 3. Roadmap Progress */}
        <div className="glass-card" style={{ padding: 20 }}>
          <div style={{ fontSize: 12, color: '#94a3b8', fontWeight: 600, textTransform: 'uppercase', marginBottom: 6 }}>
            Roadmap Milestones
          </div>
          {analytics?.tasks?.hasData ? (
            <div>
              <div style={{ fontSize: 28, fontWeight: 700, color: '#10b981', marginBottom: 2 }}>
                {analytics.tasks.percent}%
              </div>
              <div style={{ fontSize: 12, color: '#cbd5e1' }}>
                {analytics.tasks.completed} of {analytics.tasks.total} tasks completed
              </div>
              <div style={{ width: '100%', height: 4, background: 'rgba(51, 65, 85, 0.4)', borderRadius: 2, marginTop: 8, overflow: 'hidden' }}>
                <div style={{ width: `${analytics.tasks.percent}%`, height: '100%', background: '#10b981' }} />
              </div>
            </div>
          ) : (
            <div style={{ padding: '8px 0', color: '#64748b', fontSize: 13 }}>
              No data yet
              <div style={{ fontSize: 11, color: '#94a3b8', marginTop: 4 }}>
                Generate a roadmap to track milestones.
              </div>
            </div>
          )}
        </div>

        {/* 4. Interview Simulations */}
        <div className="glass-card" style={{ padding: 20 }}>
          <div style={{ fontSize: 12, color: '#94a3b8', fontWeight: 600, textTransform: 'uppercase', marginBottom: 6 }}>
            Interview Performance
          </div>
          {analytics?.interviews?.hasData ? (
            <div>
              <div style={{ fontSize: 28, fontWeight: 700, color: '#f59e0b', marginBottom: 2 }}>
                {analytics.interviews.averageScore}%
              </div>
              <div style={{ fontSize: 12, color: '#cbd5e1' }}>
                Average practice indicator ({analytics.interviews.completed} completed)
              </div>
              <div style={{ fontSize: 11, color: '#64748b', marginTop: 8 }}>
                Derived from a deterministic generic-keyword and answer-length indicator; not a quality grade.
              </div>
            </div>
          ) : (
            <div style={{ padding: '8px 0', color: '#64748b', fontSize: 13 }}>
              No data yet
              <div style={{ fontSize: 11, color: '#94a3b8', marginTop: 4 }}>
                Complete a mock interview round to see scores.
              </div>
            </div>
          )}
        </div>

        {/* 5. Learning Activity */}
        <div className="glass-card" style={{ padding: 20 }}>
          <div style={{ fontSize: 12, color: '#94a3b8', fontWeight: 600, textTransform: 'uppercase', marginBottom: 6 }}>
            Curated Learning
          </div>
          {analytics?.learning?.hasData ? (
            <div>
              <div style={{ fontSize: 28, fontWeight: 700, color: '#06b6d4', marginBottom: 2 }}>
                {analytics.learning.completedCount}
              </div>
              <div style={{ fontSize: 12, color: '#cbd5e1' }}>
                Modules completed · {analytics.learning.inProgressCount} in progress
              </div>
              <div style={{ fontSize: 11, color: '#64748b', marginTop: 8 }}>
                Saved learning progress.
              </div>
            </div>
          ) : (
            <div style={{ padding: '8px 0', color: '#64748b', fontSize: 13 }}>
              No data yet
              <div style={{ fontSize: 11, color: '#94a3b8', marginTop: 4 }}>
                Engage with learning resources to log progress.
              </div>
            </div>
          )}
        </div>
        {/* 6. Project Portfolio */}
        <div className="glass-card" style={{ padding: 20 }}>
          <div style={{ fontSize: 12, color: '#94a3b8', fontWeight: 600, textTransform: 'uppercase', marginBottom: 6 }}>
            Project Portfolio
          </div>
          {analytics?.projects?.hasData ? (
            <div>
              <div style={{ fontSize: 28, fontWeight: 700, color: '#38bdf8', marginBottom: 2 }}>
                {analytics.projects.total}
              </div>
              <div style={{ fontSize: 12, color: '#cbd5e1' }}>
                Saved projects · {analytics.projects.completed} completed
              </div>
              <div style={{ fontSize: 11, color: '#64748b', marginTop: 8 }}>
                Counts are based on projects saved to this account.
              </div>
            </div>
          ) : (
            <div style={{ padding: '8px 0', color: '#64748b', fontSize: 13 }}>
              No data yet
              <div style={{ fontSize: 11, color: '#94a3b8', marginTop: 4 }}>
                Add a project to your portfolio to track it here.
              </div>
            </div>
          )}
        </div>
      </div>

      {/* Real Telemetry Activity Feed */}
      <div className="glass-card" style={{ padding: 24 }}>
        <h3 style={{ fontSize: 16, fontWeight: 600, color: '#f8fafc', marginBottom: 4 }}>
          Recent Career Activity
        </h3>
        <p style={{ color: '#94a3b8', fontSize: 13, marginBottom: 16 }}>
          Recent career events recorded by the application. This feed is informational and is not a security audit log.
        </p>

        {(!analytics?.recentActivity || analytics.recentActivity.length === 0) ? (
          <div style={{ padding: '24px 0', textAlign: 'center', color: '#64748b', fontSize: 13 }}>
            No events recorded yet. Tracked career actions will appear here when they are saved.
          </div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            {analytics.recentActivity.map((act: any, i: number) => (
              <div
                key={i}
                style={{
                  display: 'flex',
                  justifyContent: 'space-between',
                  alignItems: 'center',
                  padding: '10px 14px',
                  background: 'rgba(15, 23, 42, 0.5)',
                  border: '1px solid rgba(51, 65, 85, 0.4)',
                  borderRadius: 8,
                  flexWrap: 'wrap',
                  gap: 8
                }}
              >
                <div>
                  <span style={{ fontSize: 13, fontWeight: 600, color: '#e2e8f0', fontFamily: 'var(--font-mono)' }}>
                    {act.eventName}
                  </span>
                  {act.data && Object.keys(act.data).length > 0 && (
                    <span style={{ fontSize: 12, color: '#94a3b8', marginLeft: 8 }}>
                      ({Object.entries(act.data).slice(0, 2).map(([k, v]) => `${k}: ${v}`).join(', ')})
                    </span>
                  )}
                </div>
                <span style={{ fontSize: 11, color: '#64748b' }}>
                  {new Date(act.timestamp).toLocaleTimeString()} · {new Date(act.timestamp).toLocaleDateString()}
                </span>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
