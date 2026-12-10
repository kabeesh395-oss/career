import { Router, Request, Response } from 'express';
import { aiProviderManager } from '../services/aiProvider.service.js';
import { AIService } from '../services/ai.service.js';
import { authenticate, AuthenticatedRequest } from '../middleware/auth.js';

const router = Router();

// GET /api/edge-ai/status
router.post('/verify', authenticate, async (_req: AuthenticatedRequest, res: Response) => {
  const result = await AIService.verifyGeminiConnectivity();
  return res.json({ gemini: result, timestamp: new Date().toISOString() });
});
router.get('/status', (req: Request, res: Response) => {
  const activeStatus = aiProviderManager.getActiveProviderStatus();
  const allProviders = aiProviderManager.getAllProvidersStatus();

  return res.json({
    activeProvider: activeStatus,
    providers: allProviders,
    competitionMetadata: {
      challenge: 'Snapdragon® AI Lab Build & Present Challenge',
      edgeAiConcept: 'Current capabilities use deterministic career utilities and optional Gemini cloud services. On-device Qualcomm Hexagon NPU inference is not implemented or validated.',
      hardwareTarget: 'Qualcomm® Snapdragon® X Elite / Snapdragon® 8 Gen 3 Mobile Platform',
      snapdragonValidation: 'Snapdragon validation pending',
      validationPolicy: 'Real hardware benchmarks require physical dev kit testing. Simulated metrics, fake NPU utilization, and fabricated latencies are strictly prohibited.',
      supportedWorkloads: [
        {
          id: 'workload_doc_parse',
          name: 'Resume text extraction',
          targetNpu: 'No NPU integration',
          format: 'Backend document parsing; no guaranteed PII stripping',
          status: 'Available (server-side parsing)',
        },
        {
          id: 'workload_skill_gap',
          name: 'Role and skill-gap comparison',
          targetNpu: 'No NPU integration',
          format: 'Deterministic configured role and skill catalog',
          status: 'Available (deterministic)',
        },
        {
          id: 'workload_jd_matcher',
          name: 'Job description alignment',
          targetNpu: 'No NPU integration',
          format: 'Exact catalog keyword overlap; not semantic matching',
          status: 'Available (deterministic)',
        },
        {
          id: 'workload_interview_eval',
          name: 'Mock interview practice indicator',
          targetNpu: 'No NPU integration',
          format: 'Deterministic text indicator; no audio evaluation',
          status: 'Available (practice only)',
        }
      ]
    },
    dataHandlingNotice: 'Some career features send user-provided text to the configured Gemini cloud service. Do not submit sensitive personal information unless you have reviewed the applicable provider and deployment data-handling terms. This status endpoint does not certify local-only processing or regulatory compliance.',
    timestamp: new Date().toISOString()
  });
});

export default router;
