import { useState } from 'react';
import { Alert, Box, Button, Checkbox, FormControlLabel, Stack, Typography } from '@mui/material';

/** Shows recovery codes once with Copy and Download .txt, and requires an acknowledgement. */
export function RecoveryCodesPanel({
  codes,
  acknowledged,
  onAcknowledgedChange,
}: {
  codes: string[];
  acknowledged: boolean;
  onAcknowledgedChange: (value: boolean) => void;
}) {
  const [copied, setCopied] = useState(false);
  const text = codes.join('\n');

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  };

  const download = () => {
    const blob = new Blob(
      [`Onboarding Diary recovery codes\nEach code can be used once.\n\n${text}\n`],
      { type: 'text/plain' },
    );
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'onboarding-diary-recovery-codes.txt';
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  };

  return (
    <Stack spacing={2}>
      <Alert severity="warning">
        <strong>Save your recovery codes.</strong> Each code works once if you lose your device. They
        won&apos;t be shown again.
      </Alert>
      <Box
        component="ul"
        aria-label="Recovery codes"
        sx={{
          display: 'grid',
          gridTemplateColumns: 'repeat(2, minmax(0, 1fr))',
          gap: 1,
          listStyle: 'none',
          p: 0,
          m: 0,
        }}
      >
        {codes.map((c) => (
          <Typography
            component="li"
            key={c}
            sx={{ fontFamily: 'monospace', bgcolor: 'action.hover', px: 1, py: 0.5, borderRadius: 1 }}
          >
            {c}
          </Typography>
        ))}
      </Box>
      <Stack direction="row" spacing={1}>
        <Button size="small" variant="outlined" onClick={() => void copy()}>
          {copied ? 'Copied' : 'Copy'}
        </Button>
        <Button size="small" variant="outlined" onClick={download}>
          Download .txt
        </Button>
      </Stack>
      <FormControlLabel
        control={<Checkbox checked={acknowledged} onChange={(e) => onAcknowledgedChange(e.target.checked)} />}
        label="I've saved these codes somewhere safe"
      />
    </Stack>
  );
}
