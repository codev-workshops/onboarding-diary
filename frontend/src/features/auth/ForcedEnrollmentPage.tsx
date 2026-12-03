import { useEffect, useState } from 'react';
import { Navigate, useNavigate } from 'react-router-dom';
import { Alert, Box, Button, CircularProgress, Paper, Stack, Step, StepLabel, Stepper, Typography } from '@mui/material';
import {
  confirmForcedEnrollment,
  startForcedEnrollment,
  type AuthResponse,
  type TotpSetup,
} from '../../api/authApi';
import { extractErrorCode, extractErrorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';
import { getLoginChallenge, landingPathFor, setLoginChallenge } from '../../auth/loginChallenge';
import { TotpSetupPanel } from '../twofactor/TotpSetupPanel';
import { RecoveryCodesPanel } from '../twofactor/RecoveryCodesPanel';

const STEPS = ['Scan', 'Confirm code', 'Recovery codes'];

/** Mandatory enrollment at `/login/enroll` (US-32); no other navigation is available. */
export function ForcedEnrollmentPage() {
  const navigate = useNavigate();
  const { user, setSession } = useAuth();
  const [challenge] = useState(() => getLoginChallenge());
  const [setup, setSetup] = useState<TotpSetup | null>(null);
  const [code, setCode] = useState('');
  const [codeError, setCodeError] = useState<string | null>(null);
  const [fatalError, setFatalError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [result, setResult] = useState<AuthResponse | null>(null);
  const [acknowledged, setAcknowledged] = useState(false);

  useEffect(() => {
    if (!challenge) {
      return;
    }
    let cancelled = false;
    startForcedEnrollment(challenge.token)
      .then((s) => !cancelled && setSetup(s))
      .catch((err) => !cancelled && setFatalError(extractErrorMessage(err, 'Your sign-in session has expired.')));
    return () => {
      cancelled = true;
    };
  }, [challenge]);

  if (!challenge && !result) {
    return <Navigate to={user ? landingPathFor(user.role) : '/login'} replace />;
  }

  const cancel = () => {
    setLoginChallenge(null);
    navigate('/login', { replace: true });
  };

  const confirm = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!challenge) {
      return;
    }
    if (!/^\d{6}$/.test(code.replace(/\s/g, ''))) {
      setCodeError('Enter the 6-digit code.');
      return;
    }
    setSubmitting(true);
    setCodeError(null);
    try {
      const res = await confirmForcedEnrollment(challenge.token, code.replace(/\s/g, ''));
      setLoginChallenge(null);
      setResult(res);
    } catch (err) {
      if (extractErrorCode(err) === 'MFA_CHALLENGE_INVALID' || extractErrorCode(err) === 'TOTP_SETUP_EXPIRED') {
        setFatalError(extractErrorMessage(err));
      } else {
        setCodeError(extractErrorMessage(err, 'The verification code is invalid or has expired.'));
      }
    } finally {
      setSubmitting(false);
    }
  };

  const finish = () => {
    if (result) {
      setSession(result.token, result.user);
      navigate(landingPathFor(result.user.role), { replace: true });
    }
  };

  const activeStep = result ? 2 : code ? 1 : 0;

  return (
    <Box
      sx={{
        minHeight: '100vh',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        bgcolor: 'background.default',
        p: 2,
      }}
    >
      <Paper sx={{ width: '100%', maxWidth: 480, p: 4 }}>
        <Stack spacing={2.5}>
          <Box>
            <Typography variant="h5" color="primary" gutterBottom>
              Onboarding Diary
            </Typography>
            <Typography variant="h6">Set up two-factor authentication</Typography>
            <Typography variant="body2" color="text.secondary">
              Your organization requires an authenticator app for your role before you can continue.
            </Typography>
          </Box>
          <Stepper activeStep={activeStep} alternativeLabel>
            {STEPS.map((label) => (
              <Step key={label}>
                <StepLabel>{label}</StepLabel>
              </Step>
            ))}
          </Stepper>

          {fatalError ? (
            <>
              <Alert severity="error">{fatalError}</Alert>
              <Button variant="contained" onClick={cancel}>
                Back to sign in
              </Button>
            </>
          ) : result ? (
            <>
              <RecoveryCodesPanel
                codes={result.recoveryCodes ?? []}
                acknowledged={acknowledged}
                onAcknowledgedChange={setAcknowledged}
              />
              <Button variant="contained" size="large" disabled={!acknowledged} onClick={finish}>
                Continue
              </Button>
            </>
          ) : !setup ? (
            <Box sx={{ display: 'flex', justifyContent: 'center', py: 4 }}>
              <CircularProgress aria-label="Loading setup" />
            </Box>
          ) : (
            <Stack spacing={2} component="form" onSubmit={(e) => void confirm(e)} noValidate>
              <TotpSetupPanel
                setup={setup}
                code={code}
                onCodeChange={(v) => {
                  setCode(v);
                  setCodeError(null);
                }}
                error={codeError}
                disabled={submitting}
              />
              <Stack direction="row" spacing={1} justifyContent="flex-end">
                <Button onClick={cancel} disabled={submitting}>
                  Cancel
                </Button>
                <Button type="submit" variant="contained" disabled={submitting}>
                  {submitting ? 'Verifying...' : 'Verify'}
                </Button>
              </Stack>
            </Stack>
          )}
        </Stack>
      </Paper>
    </Box>
  );
}
