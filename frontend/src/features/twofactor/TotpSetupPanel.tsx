import { useState } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { Box, Button, Collapse, IconButton, Stack, TextField, Tooltip, Typography } from '@mui/material';
import ContentCopyIcon from '@mui/icons-material/ContentCopy';
import type { TotpSetup } from '../../api/authApi';

function issuerAndAccount(uri: string): string {
  try {
    const label = decodeURIComponent(uri.replace(/^otpauth:\/\/totp\//, '').split('?')[0]);
    const [issuer, account] = label.split(':');
    return account ? `${issuer} (${account})` : issuer;
  } catch {
    return 'Onboarding-Diary';
  }
}

export function groupKey(key: string): string {
  return key.replace(/(.{4})/g, '$1 ').trim();
}

/** Step 1 (QR + setup key) and step 2 (confirm code) of authenticator setup. */
export function TotpSetupPanel({
  setup,
  code,
  onCodeChange,
  error,
  disabled,
}: {
  setup: TotpSetup;
  code: string;
  onCodeChange: (code: string) => void;
  error?: string | null;
  disabled?: boolean;
}) {
  const [showKey, setShowKey] = useState(false);
  const [copied, setCopied] = useState(false);

  const copyKey = async () => {
    try {
      await navigator.clipboard.writeText(setup.manualKey);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  };

  return (
    <Stack spacing={2}>
      <Typography variant="body2">
        Scan this QR code with your authenticator app. It will appear as{' '}
        <strong>{issuerAndAccount(setup.otpauthUri)}</strong>.
      </Typography>
      <Box sx={{ display: 'flex', justifyContent: 'center', p: 2, bgcolor: '#fff', borderRadius: 1 }}>
        <QRCodeSVG value={setup.otpauthUri} size={176} role="img" aria-label="Authenticator QR code" />
      </Box>
      <Box>
        <Button size="small" onClick={() => setShowKey((v) => !v)} aria-expanded={showKey}>
          {showKey ? 'Hide setup key' : "Can't scan? Enter a setup key"}
        </Button>
        <Collapse in={showKey}>
          <Stack spacing={0.5} sx={{ mt: 1 }}>
            <Typography variant="caption" color="text.secondary">
              Setup key (time-based, 6 digits, 30 s)
            </Typography>
            <Stack direction="row" spacing={1} alignItems="center">
              <Typography
                data-testid="totp-manual-key"
                sx={{ fontFamily: 'monospace', bgcolor: 'action.hover', px: 1, py: 0.5, borderRadius: 1 }}
              >
                {groupKey(setup.manualKey)}
              </Typography>
              <Tooltip title={copied ? 'Copied' : 'Copy setup key'}>
                <IconButton size="small" aria-label="Copy setup key" onClick={() => void copyKey()}>
                  <ContentCopyIcon fontSize="small" />
                </IconButton>
              </Tooltip>
            </Stack>
          </Stack>
        </Collapse>
      </Box>
      <Typography variant="caption" color="text.secondary">
        This setup expires in 10 minutes.
      </Typography>
      <TextField
        label="Code from your app"
        placeholder="123 456"
        value={code}
        disabled={disabled}
        autoComplete="one-time-code"
        error={Boolean(error)}
        helperText={error ?? 'Enter the 6-digit code shown in your authenticator app.'}
        onChange={(e) => onCodeChange(e.target.value)}
        slotProps={{ htmlInput: { inputMode: 'numeric', maxLength: 7 } }}
      />
    </Stack>
  );
}
