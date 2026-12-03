import { useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import type { AuthResponse } from '../api/authApi';
import { useAuth } from './AuthContext';
import { landingPathFor, setLoginChallenge } from './loginChallenge';

/**
 * Routes a sign-in step result: further login steps keep the challenge in memory only, and a session is
 * created only once the response is AUTHENTICATED.
 */
export function useAuthResult() {
  const navigate = useNavigate();
  const { setSession, clearSession } = useAuth();

  return useCallback(
    (result: AuthResponse, options: { email?: string; next?: string | null } = {}) => {
      if (
        (result.status === 'ENROLLMENT_REQUIRED' || result.status === 'PASSWORD_CHANGE_REQUIRED') &&
        result.challengeToken
      ) {
        clearSession();
        setLoginChallenge({ token: result.challengeToken, expiresAt: result.challengeExpiresAt, email: options.email });
        navigate(result.status === 'ENROLLMENT_REQUIRED' ? '/login/enroll' : '/login/change-password', {
          replace: true,
        });
        return;
      }
      setLoginChallenge(null);
      setSession(result.token, result.user);
      navigate(options.next ?? landingPathFor(result.user.role), {
        replace: true,
        state:
          result.recoveryCodesRemaining !== undefined
            ? { recoveryCodesRemaining: result.recoveryCodesRemaining }
            : undefined,
      });
    },
    [navigate, setSession, clearSession],
  );
}
