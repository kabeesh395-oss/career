import { Router, Response } from 'express';
import { z } from 'zod';
import fs from 'fs';
import crypto from 'crypto';
import { getDatabase } from '../db/database.js';
import { authenticate, AuthenticatedRequest } from '../middleware/auth.js';
import { uploadResume, validateResumeFile } from '../middleware/upload.js';
import { extractTextFromResume, parseResumeContent, analyzeJobDescription } from '../services/resume.service.js';
import { AIService } from '../services/ai.service.js';
import { AnalyticsService } from '../services/analytics.service.js';
import { createResumeDocx, buildProfileResumeText } from '../services/resumeExport.service.js';

const router = Router();
router.use(authenticate);

// GET /api/resume (List resumes & latest analysis)
router.get('/', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const db = getDatabase();

    const resumes = db.prepare('SELECT id, original_filename, file_size, status, created_at, updated_at FROM resumes WHERE user_id = ? ORDER BY created_at DESC').all(userId);
    const analyses = db.prepare('SELECT * FROM resume_analysis WHERE user_id = ? ORDER BY created_at DESC').all(userId);

    const formattedAnalyses = analyses.map((a: any) => ({
      ...a,
      skills_detected: JSON.parse(a.skills_detected_json || '[]'),
      strengths: JSON.parse(a.strengths_json || '[]'),
      weaknesses: JSON.parse(a.weaknesses_json || '[]'),
      recommendations: JSON.parse(a.recommendations_json || '[]')
    }));

    return res.json({
      resumes,
      latestAnalysis: formattedAnalyses[0] || null,
      analyses: formattedAnalyses
    });
  } catch (err) {
    next(err);
  }
});

function getProfileWorkExperience(userId: string) {
  return getDatabase().prepare(
    'SELECT * FROM work_experiences WHERE user_id = ? ORDER BY start_date DESC, created_at DESC'
  ).all(userId) as Array<{
    id: string; company_name: string; job_title: string; employment_type?: string | null;
    location?: string | null; start_date: string; end_date?: string | null;
    is_current: number; description?: string | null;
  }>;
}

function getProfileResumeText(userId: string): string {
  const db = getDatabase();
  const user = db.prepare('SELECT full_name, email FROM users WHERE id = ?').get(userId) as { full_name: string; email: string } | undefined;
  const profile = db.prepare(
    'SELECT headline, bio, location, education, experience_years, target_role, onboarding_completed FROM profiles WHERE user_id = ?'
  ).get(userId) as {
    headline?: string | null; bio?: string | null; location?: string | null;
    education?: string | null; experience_years?: number | null; target_role?: string | null; onboarding_completed?: number | null;
  } | undefined;
  const skills = db.prepare(`
    SELECT s.name, us.proficiency_level, us.verified
    FROM user_skills us JOIN skills s ON s.id = us.skill_id
    WHERE us.user_id = ? ORDER BY us.proficiency_level DESC, s.name ASC
  `).all(userId) as Array<{ name: string; proficiency_level: number; verified: number }>;
  const workExperiences = getProfileWorkExperience(userId);
  const projects = db.prepare(`
    SELECT title, description, repository_url, live_url, status, technologies
    FROM projects WHERE user_id = ? ORDER BY updated_at DESC
  `).all(userId) as Array<{
    title: string; description?: string | null; repository_url?: string | null;
    live_url?: string | null; status?: string | null; technologies?: string | null;
  }>;
  const safeProfile = profile ? {
    ...profile,
    target_role: profile.onboarding_completed === 1 || profile.target_role !== 'Full Stack Engineer'
      ? profile.target_role : null
  } : null;
  return buildProfileResumeText({
    fullName: user?.full_name || '',
    email: user?.email || '',
    profile: safeProfile,
    skills,
    workExperiences,
    projects
  });
}

// GET /api/resume/builder (profile-driven draft, no fabricated employment details)
router.get('/builder', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const resumeText = getProfileResumeText(req.user!.id);
    res.setHeader('Cache-Control', 'private, no-store');
    return res.json({ resumeText, source: 'saved_profile_skills_projects_work_experience', workExperiences: getProfileWorkExperience(req.user!.id) });
  } catch (err) { next(err); }
});

// GET /api/resume/builder/content (private text for browser print-to-PDF)
router.get('/builder/content', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const resumeText = getProfileResumeText(req.user!.id);
    res.setHeader('Cache-Control', 'private, no-store');
    return res.json({ filename: 'career-hub-profile-resume', text: resumeText });
  } catch (err) { next(err); }
});

// GET /api/resume/builder/export?format=docx
router.get('/builder/export', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const format = typeof req.query.format === 'string' ? req.query.format.toLowerCase() : '';
    if (format !== 'docx') {
      return res.status(422).json({ error: { code: 'UNSUPPORTED_EXPORT_FORMAT', message: 'Supported download format: docx. Use Print / Save as PDF for PDF output.' } });
    }
    const document = createResumeDocx(getProfileResumeText(req.user!.id));
    res.setHeader('Content-Type', 'application/vnd.openxmlformats-officedocument.wordprocessingml.document');
    res.setHeader('Content-Disposition', 'attachment; filename="career-hub-profile-resume.docx"');
    res.setHeader('Content-Length', document.length);
    res.setHeader('Cache-Control', 'private, no-store');
    return res.send(document);
  } catch (err) { next(err); }
});

// GET /api/resume/:id/export?format=docx
// Export only the authenticated user's previously extracted resume text.
router.get('/:id/export', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const format = typeof req.query.format === 'string' ? req.query.format.toLowerCase() : '';
    if (format !== 'docx') {
      return res.status(422).json({ error: { code: 'UNSUPPORTED_EXPORT_FORMAT', message: 'Supported download format: docx. Use Print / Save as PDF in your browser for PDF output.' } });
    }

    const resume = getDatabase().prepare(
      'SELECT original_filename, extracted_text FROM resumes WHERE id = ? AND user_id = ?'
    ).get(req.params.id, req.user!.id) as { original_filename: string; extracted_text: string | null } | undefined;
    if (!resume) {
      return res.status(404).json({ error: { code: 'RESUME_NOT_FOUND', message: 'Resume not found.' } });
    }
    if (!resume.extracted_text?.trim()) {
      return res.status(422).json({ error: { code: 'RESUME_TEXT_UNAVAILABLE', message: 'This resume has no extracted text to export.' } });
    }

    const document = createResumeDocx(resume.extracted_text);
    const baseName = resume.original_filename.replace(/\.[^.]+$/, '').replace(/[^a-zA-Z0-9_-]+/g, '-').slice(0, 60) || 'career-hub-resume';
    res.setHeader('Content-Type', 'application/vnd.openxmlformats-officedocument.wordprocessingml.document');
    res.setHeader('Content-Disposition', `attachment; filename="${baseName}.docx"`);
    res.setHeader('Content-Length', document.length);
    res.setHeader('Cache-Control', 'private, no-store');
    return res.send(document);
  } catch (err) {
    next(err);
  }
});

// GET /api/resume/:id/content (private text for browser print-to-PDF)
router.get('/:id/content', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const resume = getDatabase().prepare(
      'SELECT original_filename, extracted_text FROM resumes WHERE id = ? AND user_id = ?'
    ).get(req.params.id, req.user!.id) as { original_filename: string; extracted_text: string | null } | undefined;
    if (!resume) {
      return res.status(404).json({ error: { code: 'RESUME_NOT_FOUND', message: 'Resume not found.' } });
    }
    if (!resume.extracted_text?.trim()) {
      return res.status(422).json({ error: { code: 'RESUME_TEXT_UNAVAILABLE', message: 'This resume has no extracted text to print.' } });
    }
    res.setHeader('Cache-Control', 'private, no-store');
    return res.json({ filename: resume.original_filename, text: resume.extracted_text });
  } catch (err) {
    next(err);
  }
});

// POST /api/resume/upload
router.post('/upload', uploadResume.single('resume'), async (req: AuthenticatedRequest, res: Response, next) => {
  let retainedFile = false;
  try {
    const userId = req.user!.id;
    const file = req.file;

    if (!file) {
      return res.status(400).json({
        error: { code: 'FILE_MISSING', message: 'No resume file was uploaded. Please attach a valid PDF, TXT, or DOCX document.' }
      });
    }

    await validateResumeFile(file);

    const db = getDatabase();
    const profile = db.prepare('SELECT * FROM profiles WHERE user_id = ?').get(userId) as any;
    const requestedTargetRole = typeof req.body.targetRole === 'string' ? req.body.targetRole.trim() : '';
    if (requestedTargetRole.length > 200) {
      return res.status(422).json({
        error: { code: 'INVALID_INPUT', message: 'Target role must be 200 characters or fewer.' }
      });
    }
    const targetRole = requestedTargetRole || (typeof profile?.target_role === 'string' ? profile.target_role.trim() : '');
    if (!targetRole) {
      return res.status(422).json({
        error: { code: 'TARGET_ROLE_REQUIRED', message: 'Choose a supported target role in your profile or include one with the resume upload before running the role comparison.' },
        supportedRoles: AIService.getSupportedRoles()
      });
    }
    if (!AIService.getSupportedRoles().includes(targetRole)) {
      return res.status(422).json({
        error: { code: 'ROLE_BENCHMARK_UNAVAILABLE', message: 'No configured Career Hub benchmark exists for the selected target role.' },
        supportedRoles: AIService.getSupportedRoles()
      });
    }

    // 1. Text extraction
    let extractedText = '';
    try {
      extractedText = await extractTextFromResume(file.path, file.mimetype);
    } catch (parseErr: any) {
      return res.status(422).json({
        error: { code: 'EXTRACTION_FAILED', message: `Could not parse text from uploaded file: ${parseErr.message}` }
      });
    }

    if (!extractedText.trim()) {
      return res.status(422).json({
        error: { code: 'EMPTY_DOCUMENT', message: 'The uploaded resume contains no readable text.' }
      });
    }

    // 2. Skill parsing & heuristic metrics
    const parsedData = parseResumeContent(extractedText);

    // 3. AI / ATS Evaluation against target role
    const analysisResult = await AIService.analyzeResumeAgainstRole(
      extractedText,
      parsedData.extractedSkills,
      targetRole,
      parsedData.wordCount,
      parsedData.hasMetrics,
      parsedData.hasEducation,
      parsedData.hasExperience
    );

    const resumeId = `res_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;
    const analysisId = `ran_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;

    // 4. Atomic database persistence
    const saveResumeTx = db.transaction(() => {
      db.prepare(`
        INSERT INTO resumes (id, user_id, original_filename, stored_filename, file_size, mime_type, file_path, extracted_text, status, created_at, updated_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'analyzed', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
      `).run(
        resumeId,
        userId,
        file.originalname,
        file.filename,
        file.size,
        file.mimetype,
        file.path,
        extractedText
      );

      db.prepare(`
        INSERT INTO resume_analysis (
          id, resume_id, user_id, target_role, overall_score, impact_score, brevity_score, style_score,
          skills_detected_json, strengths_json, weaknesses_json, recommendations_json, created_at, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
      `).run(
        analysisId,
        resumeId,
        userId,
        targetRole,
        analysisResult.overallScore,
        analysisResult.impactScore,
        analysisResult.brevityScore,
        analysisResult.styleScore,
        JSON.stringify(analysisResult.skillsDetected),
        JSON.stringify(analysisResult.strengths),
        JSON.stringify(analysisResult.weaknesses),
        JSON.stringify(analysisResult.recommendations)
      );
    });

    saveResumeTx();
    retainedFile = true;

    AnalyticsService.trackEvent(userId, 'resume_uploaded_and_analyzed', {
      resumeId,
      filename: file.originalname,
      overallScore: analysisResult.overallScore,
      skillsCount: analysisResult.skillsDetected.length,
      modelUsed: analysisResult.modelUsed
    });

    const resumeRecord = db.prepare('SELECT id, original_filename, file_size, status, created_at, updated_at FROM resumes WHERE id = ?').get(resumeId);

    return res.status(201).json({
      resume: resumeRecord,
      analysis: {
        id: analysisId,
        resume_id: resumeId,
        target_role: targetRole,
        overall_score: analysisResult.overallScore,
        impact_score: analysisResult.impactScore,
        brevity_score: analysisResult.brevityScore,
        style_score: analysisResult.styleScore,
        skills_detected: analysisResult.skillsDetected,
        strengths: analysisResult.strengths,
        weaknesses: analysisResult.weaknesses,
        recommendations: analysisResult.recommendations,
        model_used: analysisResult.modelUsed
      }
    });
  } catch (err) {
    next(err);
  } finally {
    const file = req.file;
    if (file && !retainedFile) {
      try {
        fs.unlinkSync(file.path);
      } catch (cleanupError: any) {
        if (cleanupError?.code !== 'ENOENT') {
          console.error('[Resume] Failed to clean up rejected upload.');
        }
      }
    }
  }
});

// POST /api/resume/analyze-jd (Job Description Analyzer vs Resume)
router.post('/analyze-jd', async (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const input = z.object({
      jobDescription: z.string().trim().min(1).max(30000),
      resumeId: z.string().trim().min(1).max(100).optional()
    }).safeParse(req.body);
    if (!input.success) {
      return res.status(422).json({
        error: { code: 'INVALID_INPUT', message: 'Provide a job description between 1 and 30,000 characters and a valid optional resume ID.' }
      });
    }
    const { jobDescription, resumeId } = input.data;
    const db = getDatabase();

    // A caller-supplied resume ID must resolve to this authenticated account.
    let resumeText = '';
    let usedResumeId = resumeId || null;
    if (resumeId) {
      const resume = db.prepare('SELECT extracted_text FROM resumes WHERE id = ? AND user_id = ?').get(resumeId, userId) as { extracted_text: string | null } | undefined;
      if (!resume) {
        return res.status(404).json({ error: { code: 'RESUME_NOT_FOUND', message: 'Resume not found.' } });
      }
      if (!resume.extracted_text?.trim()) {
        return res.status(422).json({ error: { code: 'RESUME_TEXT_UNAVAILABLE', message: 'The selected resume has no extracted text to compare.' } });
      }
      resumeText = resume.extracted_text;
    } else {
      const latestResume = db.prepare('SELECT id, extracted_text FROM resumes WHERE user_id = ? ORDER BY created_at DESC LIMIT 1').get(userId) as any;
      if (latestResume) {
        resumeText = latestResume.extracted_text || '';
        usedResumeId = latestResume.id;
      }
    }

    // Get candidate's registered skills
    const userSkills = db.prepare(`
      SELECT s.name 
      FROM user_skills us 
      JOIN skills s ON us.skill_id = s.id 
      WHERE us.user_id = ?
    `).all(userId) as Array<{ name: string }>;

    const analysis = analyzeJobDescription(
      jobDescription,
      resumeText,
      userSkills.map(s => s.name)
    );

    AnalyticsService.trackEvent(userId, 'job_description_analyzed', {
      resumeId: usedResumeId,
      matchPercent: analysis.overallMatchPercent,
      matchedCount: analysis.matchedSkills.length,
      missingCount: analysis.missingSkills.length
    });

    return res.json({
      success: true,
      analysis,
      candidateResumeUsed: Boolean(resumeText),
      resumeId: usedResumeId
    });
  } catch (err) {
    next(err);
  }
});

// DELETE /api/resume/:resumeId
router.delete('/:resumeId', (req: AuthenticatedRequest, res: Response, next) => {
  try {
    const userId = req.user!.id;
    const { resumeId } = req.params;
    const db = getDatabase();

    const resume = db.prepare('SELECT * FROM resumes WHERE id = ? AND user_id = ?').get(resumeId, userId) as any;
    if (!resume) {
      return res.status(404).json({
        error: { code: 'RESUME_NOT_FOUND', message: 'Resume not found or you do not have permission to delete it.' }
      });
    }

    // Delete file from disk if present
    if (resume.file_path && fs.existsSync(resume.file_path)) {
      try {
        fs.unlinkSync(resume.file_path);
      } catch (e) {
        console.warn('Could not remove file on disk:', e);
      }
    }

    db.prepare('DELETE FROM resumes WHERE id = ? AND user_id = ?').run(resumeId, userId);

    return res.json({ success: true, message: 'Resume and associated analysis successfully deleted.' });
  } catch (err) {
    next(err);
  }
});

export default router;
