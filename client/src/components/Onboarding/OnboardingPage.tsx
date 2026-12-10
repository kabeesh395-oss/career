import { useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../../api/client';
import { useAuth } from '../../context/AuthContext';

interface SkillOption {
  id: string;
  name: string;
  category: string;
}

interface OnboardingPageProps {
  onComplete: () => void;
  onSkip: () => void;
}

export default function OnboardingPage({ onComplete, onSkip }: OnboardingPageProps) {
  const { user, profile, refreshProfile } = useAuth();
  const activeUserId = useRef<string | undefined>(user?.id);
  activeUserId.current = user?.id;
  const [roles, setRoles] = useState<string[]>([]);
  const [skills, setSkills] = useState<SkillOption[]>([]);
  const [targetRole, setTargetRole] = useState('');
  const [experienceYears, setExperienceYears] = useState('0');
  const [selectedSkillIds, setSelectedSkillIds] = useState<string[]>([]);
  const [skillSearch, setSkillSearch] = useState('');
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    let active = true;
    const loadOptions = async () => {
      setLoading(true);
      setError('');
      try {
        const [roleData, skillData] = await Promise.all([
          api('/career/supported-roles'),
          api('/career/skills-catalog'),
        ]);
        if (!active) return;
        const roleOptions = Array.isArray(roleData.roles)
          ? roleData.roles.filter((role: unknown): role is string => typeof role === 'string' && role.trim().length > 0)
          : [];
        const skillOptions = Array.isArray(skillData.skills)
          ? skillData.skills.filter((skill: any) =>
              typeof skill?.id === 'string' && typeof skill?.name === 'string' && typeof skill?.category === 'string'
            )
          : [];
        setRoles(roleOptions);
        setSkills(skillOptions);
        setTargetRole((current) => current || roleOptions.find((role: string) =>
          role.toLowerCase() === String(profile?.target_role || '').toLowerCase()
        ) || '');
        setExperienceYears(String(profile?.experience_years ?? 0));
      } catch (err: any) {
        if (active) setError(err?.message || 'Could not load onboarding options.');
      } finally {
        if (active) setLoading(false);
      }
    };
    loadOptions();
    return () => { active = false; };
  }, [user?.id, profile?.target_role, profile?.experience_years]);

  useEffect(() => {
    setTargetRole('');
    setExperienceYears('0');
    setSelectedSkillIds([]);
    setSkillSearch('');
    setError('');
    setSubmitting(false);
  }, [user?.id]);

  const filteredSkills = useMemo(() => {
    const query = skillSearch.trim().toLowerCase();
    return skills.filter(skill =>
      !query || skill.name.toLowerCase().includes(query) || skill.category.toLowerCase().includes(query)
    ).slice(0, 60);
  }, [skills, skillSearch]);

  const toggleSkill = (skillId: string) => {
    setSelectedSkillIds(current => {
      if (current.includes(skillId)) return current.filter(id => id !== skillId);
      if (current.length >= 12) return current;
      return [...current, skillId];
    });
  };

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!user?.id) return;
    const requestedUserId = user.id;
    const isCurrentUser = () => activeUserId.current === requestedUserId;
    const years = Number(experienceYears);
    if (!targetRole) {
      setError('Choose a target role to continue.');
      return;
    }
    if (!Number.isFinite(years) || years < 0 || years > 50) {
      setError('Enter experience between 0 and 50 years. Use 0 if you have no professional experience.');
      return;
    }

    setSubmitting(true);
    setError('');
    try {
      const result = await api('/profile/onboarding', {
        method: 'POST',
        body: JSON.stringify({ targetRole, experienceYears: years, selectedSkillIds }),
      });
      if (!isCurrentUser()) return;
      if (!result.profile || Number(result.profile.onboarding_completed) !== 1) {
        throw new Error('The server did not confirm onboarding completion. Your progress was not marked complete.');
      }
      const refreshed = await refreshProfile();
      if (!isCurrentUser()) return;
      if (!refreshed) throw new Error('Setup was saved, but the profile could not be refreshed. Reload the page to continue.');
      onComplete();
    } catch (err: any) {
      if (isCurrentUser()) setError(err?.message || 'Could not save onboarding details.');
    } finally {
      if (isCurrentUser()) setSubmitting(false);
    }
  };

  return (
    <main style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: '24px 16px', background: 'hsl(var(--bg-base))' }}>
      <section className="glass-card" style={{ width: '100%', maxWidth: 760, padding: 24, display: 'flex', flexDirection: 'column', gap: 18 }}>
        <div>
          <span className="badge badge-primary">CAREER HUB SETUP</span>
          <h1 style={{ color: '#f8fafc', fontSize: 25, fontWeight: 800, margin: '12px 0 6px' }}>Set your career starting point</h1>
          <p style={{ color: '#94a3b8', fontSize: 13, lineHeight: 1.6, margin: 0 }}>
            Choose the role you are working toward, record your actual experience, and optionally select skills you already know. You can edit these details later.
          </p>
        </div>

        {loading ? (
          <div role="status" style={{ color: '#94a3b8', padding: 24, textAlign: 'center' }}>Loading supported roles and skills…</div>
        ) : (
          <form onSubmit={submit} style={{ display: 'flex', flexDirection: 'column', gap: 18 }}>
            <div>
              <label htmlFor="onboarding-target-role" style={{ display: 'block', color: '#cbd5e1', fontSize: 13, marginBottom: 7 }}>Target role</label>
              <select
                id="onboarding-target-role"
                className="input-field"
                value={targetRole}
                onChange={event => setTargetRole(event.target.value)}
                required
              >
                <option value="">Choose a supported role</option>
                {roles.map(role => <option key={role} value={role}>{role}</option>)}
              </select>
            </div>

            <div>
              <label htmlFor="onboarding-experience" style={{ display: 'block', color: '#cbd5e1', fontSize: 13, marginBottom: 7 }}>Professional experience (years)</label>
              <input
                id="onboarding-experience"
                className="input-field"
                type="number"
                min="0"
                max="50"
                step="0.5"
                value={experienceYears}
                onChange={event => setExperienceYears(event.target.value)}
                required
              />
              <p style={{ color: '#94a3b8', fontSize: 11, margin: '6px 0 0' }}>Enter 0 if you are a student or have no professional experience. Coursework and personal projects belong in your project history, not employment years.</p>
            </div>

            <div>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10, marginBottom: 7 }}>
                <label htmlFor="onboarding-skill-search" style={{ color: '#cbd5e1', fontSize: 13 }}>Skills you currently know (optional)</label>
                <span style={{ color: '#94a3b8', fontSize: 11 }}>{selectedSkillIds.length}/12 selected</span>
              </div>
              <p style={{ color: '#94a3b8', fontSize: 11, lineHeight: 1.5, margin: '0 0 10px' }}>
                Selected skills are saved as self-reported at level 3/5. They are not verified credentials; you can adjust proficiency later.
              </p>
              <input
                id="onboarding-skill-search"
                className="input-field"
                type="search"
                placeholder="Search skills or categories…"
                value={skillSearch}
                onChange={event => setSkillSearch(event.target.value)}
              />
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: 8, marginTop: 10, maxHeight: 260, overflowY: 'auto' }}>
                {filteredSkills.map(skill => (
                  <label key={skill.id} style={{ display: 'flex', alignItems: 'flex-start', gap: 8, padding: 10, border: '1px solid rgba(148,163,184,0.18)', borderRadius: 9, color: '#cbd5e1', fontSize: 12, cursor: 'pointer' }}>
                    <input type="checkbox" checked={selectedSkillIds.includes(skill.id)} onChange={() => toggleSkill(skill.id)} disabled={!selectedSkillIds.includes(skill.id) && selectedSkillIds.length >= 12} />
                    <span><strong>{skill.name}</strong><span style={{ display: 'block', color: '#94a3b8', marginTop: 2 }}>{skill.category}</span></span>
                  </label>
                ))}
                {filteredSkills.length === 0 && <p style={{ color: '#94a3b8', fontSize: 12 }}>No matching skills. You can add skills later from the Skills section.</p>}
              </div>
            </div>

            {error && <div role="alert" style={{ color: '#f87171', background: 'rgba(239,68,68,0.1)', borderRadius: 8, padding: 10, fontSize: 12 }}>{error}</div>}

            <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', justifyContent: 'space-between', alignItems: 'center' }}>
              <button type="button" className="btn-secondary" onClick={onSkip} disabled={submitting}>Do this later</button>
              <button type="submit" className="btn-primary" disabled={submitting || !roles.length}>
                {submitting ? 'Saving setup…' : 'Save and open Career Hub'}
              </button>
            </div>
          </form>
        )}

        {!loading && error && (
          <button type="button" className="btn-secondary" onClick={() => window.location.reload()} style={{ alignSelf: 'flex-start' }}>
            Retry loading setup
          </button>
        )}
      </section>
    </main>
  );
}
