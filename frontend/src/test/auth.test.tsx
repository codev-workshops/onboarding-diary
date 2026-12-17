import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError, setUnauthorizedHandler, TOKEN_KEY } from '../api/client'
import type { User } from '../api/types'
import { AuthProvider } from '../auth/AuthContext'
import { ProtectedRoute } from '../auth/ProtectedRoute'
import { LoginPage } from '../pages/AuthPages'

const recruit: User = {
  id: 2, email: 'amy@acme.com', fullName: 'Amy', role: 'Recruit', department: 'Eng',
  startDate: '2026-12-01', managerId: null, managerName: null, isActive: true,
}

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/problem+json' } })

function renderAt(path: string, element = <div />) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/admin" element={<ProtectedRoute roles={['Admin']}><p>Admin area</p></ProtectedRoute>} />
          <Route path="/" element={<ProtectedRoute>{element}<p>Home</p></ProtectedRoute>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  )
}

afterEach(() => vi.unstubAllGlobals())

describe('login page', () => {
  it('shows field errors on empty submit without calling the API', async () => {
    const fetchMock = vi.fn()
    vi.stubGlobal('fetch', fetchMock)
    renderAt('/login')

    await userEvent.click(screen.getByRole('button', { name: 'Log in' }))

    expect(screen.getByText('Please enter your email address')).toBeInTheDocument()
    expect(screen.getByText('Please enter your password')).toBeInTheDocument()
    expect(screen.getByLabelText('Email')).toHaveAttribute('aria-invalid', 'true')
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('shows the server message for bad credentials', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(401, { title: 'Invalid email or password.' })))
    renderAt('/login')

    await userEvent.type(screen.getByLabelText('Email'), 'amy@acme.com')
    await userEvent.type(screen.getByLabelText('Password'), 'wrong-pass1')
    await userEvent.click(screen.getByRole('button', { name: 'Log in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password.')
  })
})

describe('protected routes', () => {
  it('redirects anonymous users to login with returnTo', () => {
    renderAt('/admin')
    expect(screen.getByRole('heading', { name: 'Welcome back' })).toBeInTheDocument()
  })

  it('blocks roles that are not allowed', () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, recruit)))
    localStorage.setItem(TOKEN_KEY, 'token')
    localStorage.setItem('od.user', JSON.stringify(recruit))
    renderAt('/admin')
    expect(screen.getByText("You don't have access to this page")).toBeInTheDocument()
    expect(screen.queryByText('Admin area')).not.toBeInTheDocument()
  })
})

describe('api client', () => {
  it('maps validation errors to camelCase fields', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(400, { title: 'x', errors: { ResolutionNotes: ['Required.'] } })))
    const error = await api('/issues').catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).fieldErrors).toEqual({ resolutionNotes: 'Required.' })
  })

  it('on 401 with a token, clears the session and returns to login', async () => {
    localStorage.setItem(TOKEN_KEY, 'expired')
    localStorage.setItem('od.user', JSON.stringify(recruit))
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(401, {})))
    renderAt('/')

    await waitFor(() => expect(screen.getByRole('heading', { name: 'Welcome back' })).toBeInTheDocument())
    expect(screen.getByRole('alert')).toHaveTextContent('Your session has expired')
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull()
    setUnauthorizedHandler(null)
  })
})
