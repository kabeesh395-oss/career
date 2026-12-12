import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import ProjectsPage from './ProjectsPage';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('Portfolio project journeys', () => {
  afterEach(() => vi.restoreAllMocks());

  beforeEach(() => {
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({ user: { id: 'user-a' } } as any);
  });

  it('creates, edits and confirms deletion of a saved project', async () => {
    let projects: any[] = [];
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/projects' && (!options || options.method === 'GET')) return { projects };
      if (endpoint === '/projects' && options?.method === 'POST') {
        const project = { id: 'project-1', ...JSON.parse(options.body) };
        projects = [project];
        return { project };
      }
      if (endpoint === '/projects/project-1' && options?.method === 'PUT') {
        const project = { id: 'project-1', ...JSON.parse(options.body) };
        projects = [project];
        return { project };
      }
      if (endpoint === '/projects/project-1' && options?.method === 'DELETE') {
        projects = [];
        return { success: true };
      }
      return {};
    });

    render(<ProjectsPage />);
    fireEvent.click(await screen.findByRole('button', { name: '+ New Project' }));
    fireEvent.change(screen.getByPlaceholderText('Project Title (min 2 characters)'), { target: { value: 'Career API' } });
    fireEvent.change(screen.getByPlaceholderText('Description'), { target: { value: 'A tested REST API.' } });
    fireEvent.change(screen.getByPlaceholderText('Technologies (e.g. React, Node.js, PostgreSQL)'), { target: { value: 'TypeScript, SQLite' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save Project' }));

    expect(await screen.findByText('Career API')).toBeTruthy();
    expect(apiClient.api).toHaveBeenCalledWith('/projects', expect.objectContaining({ method: 'POST' }));

    fireEvent.click(screen.getByRole('button', { name: 'Edit' }));
    expect(screen.getByRole('heading', { name: 'Edit Project' })).toBeTruthy();
    fireEvent.change(screen.getByPlaceholderText('Description'), { target: { value: 'A tested and documented REST API.' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save Project' }));
    await waitFor(() => expect(apiClient.api).toHaveBeenCalledWith('/projects/project-1', expect.objectContaining({ method: 'PUT' })));

    fireEvent.click(screen.getByRole('button', { name: 'Delete' }));
    expect(screen.getByRole('group', { name: 'Confirm deletion of Career API' })).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(screen.getByText('Career API')).toBeTruthy();
    expect(apiClient.api).not.toHaveBeenCalledWith('/projects/project-1', expect.objectContaining({ method: 'DELETE' }));

    fireEvent.click(screen.getByRole('button', { name: 'Delete' }));
    fireEvent.click(screen.getByRole('button', { name: 'Confirm delete' }));
    await waitFor(() => expect(screen.getByText(/No portfolio projects yet/)).toBeTruthy());
    expect(apiClient.api).toHaveBeenCalledWith('/projects/project-1', expect.objectContaining({ method: 'DELETE' }));
  });

  it('does not render unsafe legacy project links', async () => {
    vi.spyOn(apiClient, 'api').mockResolvedValueOnce({
      projects: [{
        id: 'legacy-project',
        title: 'Legacy Project',
        status: 'completed',
        repository_url: 'javascript:alert(1)',
        live_url: 'data:text/html,<script>alert(1)</script>'
      }]
    } as any);

    render(<ProjectsPage />);
    expect(await screen.findByText('Legacy Project')).toBeTruthy();
    expect(screen.queryByRole('link', { name: 'Repository →' })).toBeNull();
    expect(screen.queryByRole('link', { name: 'Live Demo →' })).toBeNull();
  });

  it('ignores a project save response returned after the account changes', async () => {
    let userId = 'user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId } } as any));
    let resolveCreate!: (value: any) => void;
    const create = new Promise(resolve => { resolveCreate = resolve; });
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/projects' && (!options || options.method === 'GET')) {
        return { projects: userId === 'user-a' ? [] : [{ id: 'project-b', title: 'Account B Project', status: 'in_progress', description: 'Owned by B' }] };
      }
      if (endpoint === '/projects' && options?.method === 'POST') return create as any;
      return {};
    });

    const view = render(<ProjectsPage />);
    fireEvent.click(await screen.findByRole('button', { name: '+ New Project' }));
    fireEvent.change(screen.getByPlaceholderText('Project Title (min 2 characters)'), { target: { value: 'Account A Pending Project' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save Project' }));

    userId = 'user-b';
    view.rerender(<ProjectsPage />);
    expect(await screen.findByText('Account B Project')).toBeTruthy();
    resolveCreate({ project: { id: 'project-a', title: 'Account A Pending Project', status: 'in_progress' } });

    await waitFor(() => expect(screen.queryByText('Account A Pending Project')).toBeNull());
    expect(screen.getByText('Account B Project')).toBeTruthy();
    expect(screen.queryByRole('heading', { name: 'New Project' })).toBeNull();
  });

  it('clears prior account projects and reloads when the authenticated user changes', async () => {
    let userId = 'user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId } } as any));
    const api = vi.spyOn(apiClient, 'api').mockImplementation(async () => ({
      projects: [{
        id: `project-${userId}`,
        title: userId === 'user-a' ? 'Account A Project' : 'Account B Project',
        status: 'in_progress',
        description: 'Account-scoped project'
      }]
    }));

    const view = render(<ProjectsPage />);
    expect(await screen.findByText('Account A Project')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Edit' }));
    expect(screen.getByRole('heading', { name: 'Edit Project' })).toBeTruthy();
    userId = 'user-b';
    view.rerender(<ProjectsPage />);

    expect(await screen.findByText('Account B Project')).toBeTruthy();
    expect(screen.queryByRole('heading', { name: 'Edit Project' })).toBeNull();
    expect(screen.queryByText('Account A Project')).toBeNull();
    expect(api).toHaveBeenCalledTimes(2);
  });
});
