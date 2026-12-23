export interface GitHubRepoSummary {
  name: string;
  description: string | null;
  html_url: string;
  language: string | null;
  stargazers_count: number;
  forks_count: number;
  updated_at: string;
}

export interface GitHubProfileAnalysis {
  username: string;
  publicRepoCount: number;
  repositoriesAnalyzed: number;
  totalStars: number;
  totalForks: number;
  topLanguages: Array<{ language: string; count: number; percentage: number }>;
  recentRepositories: GitHubRepoSummary[];
  syncedAt: string;
}

export function summarizeGitHubRepositories(
  repos: any[],
  publicRepoCount: number
): Omit<GitHubProfileAnalysis, 'username' | 'syncedAt'> {
  let totalStars = 0;
  let totalForks = 0;
  const languageCounts: Record<string, number> = {};

  for (const repo of repos) {
    totalStars += Number.isFinite(repo.stargazers_count) ? repo.stargazers_count : 0;
    totalForks += Number.isFinite(repo.forks_count) ? repo.forks_count : 0;
    if (typeof repo.language === 'string' && repo.language.trim()) {
      languageCounts[repo.language] = (languageCounts[repo.language] || 0) + 1;
    }
  }

  const totalLangInstances = Object.values(languageCounts).reduce((sum, count) => sum + count, 0);
  const topLanguages = Object.entries(languageCounts)
    .map(([language, count]) => ({
      language,
      count,
      percentage: totalLangInstances > 0 ? Math.round((count / totalLangInstances) * 100) : 0
    }))
    .sort((a, b) => b.count - a.count);

  return {
    publicRepoCount,
    repositoriesAnalyzed: repos.length,
    totalStars,
    totalForks,
    topLanguages,
    recentRepositories: repos.slice(0, 10).map(repo => ({
      name: String(repo.name || ''),
      description: typeof repo.description === 'string' ? repo.description : null,
      html_url: String(repo.html_url || ''),
      language: typeof repo.language === 'string' ? repo.language : null,
      stargazers_count: Number.isFinite(repo.stargazers_count) ? repo.stargazers_count : 0,
      forks_count: Number.isFinite(repo.forks_count) ? repo.forks_count : 0,
      updated_at: String(repo.updated_at || '')
    }))
  };
}

export class GitHubService {
  public static async fetchAndAnalyzeGitHubProfile(username: string): Promise<GitHubProfileAnalysis> {
    const cleanUsername = username.trim().replace(/^@/, '');
    if (!/^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,37}[a-zA-Z0-9])?$/.test(cleanUsername)) {
      throw new Error('Enter a valid GitHub username.');
    }

    const baseUrl = `https://api.github.com/users/${encodeURIComponent(cleanUsername)}`;
    const headers: Record<string, string> = {
      'User-Agent': 'Career-Hub-Profile-Lookup',
      'Accept': 'application/vnd.github+json'
    };
    if (process.env.GITHUB_TOKEN) headers['Authorization'] = `Bearer ${process.env.GITHUB_TOKEN}`;

    const [profileResponse, reposResponse] = await Promise.all([
      fetch(baseUrl, { headers, signal: AbortSignal.timeout(10000) }),
      fetch(`${baseUrl}/repos?per_page=100&sort=updated`, { headers, signal: AbortSignal.timeout(10000) })
    ]);

    if (profileResponse.status === 404 || reposResponse.status === 404) {
      throw new Error('GitHub user was not found.');
    }
    if (profileResponse.status === 403 || reposResponse.status === 403) {
      throw new Error('GitHub API rate limit exceeded. Please try again later.');
    }
    if (!profileResponse.ok || !reposResponse.ok) {
      throw new Error('GitHub public profile lookup failed. Please try again later.');
    }

    const [profile, repos] = await Promise.all([
      profileResponse.json() as Promise<{ public_repos?: unknown }>,
      reposResponse.json() as Promise<any[]>
    ]);
    if (!Array.isArray(repos) || !Number.isSafeInteger(profile.public_repos) || Number(profile.public_repos) < 0) {
      throw new Error('GitHub returned an invalid public profile response.');
    }

    return {
      username: cleanUsername,
      ...summarizeGitHubRepositories(repos, Number(profile.public_repos)),
      syncedAt: new Date().toISOString()
    };
  }
}
