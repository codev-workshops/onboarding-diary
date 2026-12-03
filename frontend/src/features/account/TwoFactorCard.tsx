import { useState } from 'react';
import {
  Alert,
  Box,
  Button,
  Chip,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Paper,
  Stack,
  Tooltip,
  Typography,
} from '@mui/material';
import {
  confirmDeviceChange,
  confirmTotpEnrollment,
  regenerateRecoveryCodes,
  startDeviceChange,
  startTotpEnrollment,
  unenrollTotp,
  type AuthResponse,
  type TotpSetup,
} from '../../api/authApi';
import { extractErrorCode, extractErrorMessage } from '../../api/client';
import type { TwoFactorStatus } from '../../api/types';
import { useAuth } from '../../auth/AuthContext';
import { RecoveryCodesPanel } from '../twofactor/RecoveryCodesPanel';
import { TotpSetupPanel } from '../twofactor/TotpSetupPanel';
import {
  VerificationCodeField,
  emptyVerification,
  isVerificationComplete,
  toPayload,
  type VerificationValue,
} from '../twofactor/VerificationCodeField';

type Flow = 'enroll' | 'device' | 'regenerate' | 'unenroll' | null;

const TITLES: Record<Exclude<Flow, null>, string> = {
  enroll: 'Set up authenticator',
  device: 'Change device',
  regenerate: 'Regenerate recovery codes',
  unenroll: 'Turn off two-factor authentication?',
};

function formatDate(value: string | null): string {
  if (!value) {
    return '';
  }
  return new Date(value).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' });
}

/** Account "Two-factor authentication" card (US-31, US-34..US-36); hidden when NOT_AVAILABLE. */
export function TwoFactorCard({ status }: { status: TwoFactorStatus }) {
  const { setSession, refreshProfile } = useAuth();
  const [flow, setFlow] = useState<Flow>(null);
  const [setup, setSetup] = useState<TotpSetup | null>(null);
  const [code, setCode] = useState('');
  const [verification, setVerification] = useState<VerificationValue>(emptyVerification);
  const [codes, setCodes] = useState<string[] | null>(null);
  const [acknowledged, setAcknowledged] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

  if (status.policy === 'NOT_AVAILABLE') {
    return null;
  }

  const reset = () => {
    setSetup(null);
    setCode('');
    setVerification(emptyVerification);
    setCodes(null);
    setAcknowledged(false);
    setError(null);
  };

  const open = async (next: Exclude<Flow, null>) => {
    reset();
    setNotice(null);
    setFlow(next);
    if (next === 'enroll') {
      setBusy(true);
      try {
        setSetup(await startTotpEnrollment());
      } catch (err) {
        setError(extractErrorMessage(err));
      } finally {
        setBusy(false);
      }
    }
  };

  const close = () => {
    const hadCodes = codes !== null;
    setFlow(null);
    reset();
    if (hadCodes) {
      void refreshProfile();
    }
  };

  const applySession = (res: AuthResponse) => {
    setSession(res.token, res.user);
  };

  const run = async (action: () => Promise<void>) => {
    setBusy(true);
    setError(null);
    try {
      await action();
    } catch (err) {
      if (extractErrorCode(err) === 'SESSION_REVOKED') {
        return;
      }
      setError(extractErrorMessage(err, 'The verification code is invalid or has expired.'));
    } finally {
      setBusy(false);
    }
  };

  const requireVerification = (): boolean => {
    if (!isVerificationComplete(verification)) {
      setError(verification.useRecovery ? 'Enter a recovery code like XXXXX-XXXXX.' : 'Enter the 6-digit code.');
      return false;
    }
    return true;
  };

  const requireNewCode = (): boolean => {
    if (!/^\d{6}$/.test(code.replace(/\s/g, ''))) {
      setError('Enter the 6-digit code.');
      return false;
    }
    return true;
  };

  const submit = () => {
    if (flow === 'enroll' && setup && !codes) {
      if (!requireNewCode()) return;
      void run(async () => {
        const res = await confirmTotpEnrollment(code.replace(/\s/g, ''));
        applySession(res);
        setCodes(res.recoveryCodes ?? []);
      });
    } else if (flow === 'device' && !setup) {
      if (!requireVerification()) return;
      void run(async () => setSetup(await startDeviceChange(toPayload(verification))));
    } else if (flow === 'device' && setup) {
      if (!requireNewCode()) return;
      void run(async () => {
        applySession(await confirmDeviceChange(code.replace(/\s/g, '')));
        setFlow(null);
        reset();
        setNotice('Your new device is set up. Other sessions have been signed out.');
      });
    } else if (flow === 'regenerate' && !codes) {
      if (!requireVerification()) return;
      void run(async () => setCodes(await regenerateRecoveryCodes(toPayload(verification))));
    } else if (flow === 'unenroll') {
      if (!requireVerification()) return;
      void run(async () => {
        applySession(await unenrollTotp(toPayload(verification)));
        setFlow(null);
        reset();
        setNotice('Two-factor authentication is off. Other sessions have been signed out.');
      });
    }
  };

  const showingCodes = codes !== null;
  const needsVerification = (flow === 'device' && !setup) || (flow === 'regenerate' && !codes) || flow === 'unenroll';
  const needsNewCode = (flow === 'enroll' || flow === 'device') && setup !== null && !showingCodes;
  const mandatory = status.policy === 'MANDATORY';

  return (
    <Paper sx={{ p: 3 }}>
      <Stack spacing={1.5}>
        <Stack direction="row" spacing={1} alignItems="center">
          <Typography variant="h6">Two-factor authentication</Typography>
          <Chip size="small" label={status.enrolled ? 'On' : 'Off'} color={status.enrolled ? 'success' : 'default'} />
        </Stack>
        {notice && (
          <Alert severity="success" onClose={() => setNotice(null)}>
            {notice}
          </Alert>
        )}
        {status.enrolled ? (
          <>
            <Typography variant="body2" color="text.secondary">
              Authenticator added {formatDate(status.enrolledAt)} · {status.recoveryCodesRemaining} of 10 recovery
              codes left · {mandatory ? 'Required for your role' : 'Optional for your role'}
            </Typography>
            <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap>
              <Button variant="outlined" size="small" onClick={() => void open('device')}>
                Change device
              </Button>
              <Button variant="outlined" size="small" onClick={() => void open('regenerate')}>
                Regenerate recovery codes
              </Button>
              {mandatory ? (
                <Tooltip title="Two-factor is required for your role by your organization.">
                  <span>
                    <Button variant="outlined" size="small" color="error" disabled>
                      Turn off
                    </Button>
                  </span>
                </Tooltip>
              ) : (
                <Button variant="outlined" size="small" color="error" onClick={() => void open('unenroll')}>
                  Turn off
                </Button>
              )}
            </Stack>
            {mandatory && (
              <Typography variant="caption" color="text.secondary">
                Two-factor authentication is required by your organization and can&apos;t be turned off.
              </Typography>
            )}
          </>
        ) : (
          <>
            <Typography variant="body2">
              Protect your account with a second step at sign-in. You&apos;ll enter a 6-digit code from an
              authenticator app (Google Authenticator, Microsoft Authenticator, 1Password, …).
            </Typography>
            <Box>
              <Button variant="contained" size="small" onClick={() => void open('enroll')}>
                Enable two-factor authentication
              </Button>
            </Box>
          </>
        )}
      </Stack>

      <Dialog open={flow !== null} onClose={busy || showingCodes ? undefined : close} fullWidth maxWidth="xs">
        <DialogTitle>{flow ? (showingCodes ? 'Your recovery codes' : TITLES[flow]) : ''}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            {error && <Alert severity="error">{error}</Alert>}
            {showingCodes && codes ? (
              <RecoveryCodesPanel codes={codes} acknowledged={acknowledged} onAcknowledgedChange={setAcknowledged} />
            ) : (
              <>
                {flow === 'unenroll' && (
                  <Typography variant="body2">
                    Your authenticator and recovery codes will be removed, and other sessions will be signed out.
                  </Typography>
                )}
                {flow === 'regenerate' && (
                  <Typography variant="body2">Your current recovery codes will stop working.</Typography>
                )}
                {flow === 'device' && !setup && (
                  <Typography variant="body2">
                    Confirm with a code from your current device or a recovery code.
                  </Typography>
                )}
                {needsVerification && (
                  <VerificationCodeField
                    value={verification}
                    onChange={(v) => {
                      setVerification(v);
                      setError(null);
                    }}
                    autoFocus
                    disabled={busy}
                  />
                )}
                {needsNewCode && setup && (
                  <TotpSetupPanel
                    setup={setup}
                    code={code}
                    onCodeChange={(v) => {
                      setCode(v);
                      setError(null);
                    }}
                    disabled={busy}
                  />
                )}
              </>
            )}
          </Stack>
        </DialogContent>
        <DialogActions>
          {showingCodes ? (
            <Button variant="contained" disabled={!acknowledged} onClick={close}>
              Done
            </Button>
          ) : (
            <>
              <Button onClick={close} disabled={busy}>
                Cancel
              </Button>
              <Button
                variant="contained"
                color={flow === 'unenroll' ? 'error' : 'primary'}
                disabled={busy || (flow === 'enroll' && !setup)}
                onClick={submit}
              >
                {flow === 'unenroll' ? 'Turn off' : needsNewCode ? 'Verify' : 'Continue'}
              </Button>
            </>
          )}
        </DialogActions>
      </Dialog>
    </Paper>
  );
}
