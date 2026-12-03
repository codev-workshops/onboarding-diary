import { Tooltip, Typography } from '@mui/material';

export function TruncatedTooltipText({
  text,
  maxWidth = 260,
}: {
  text: string | null | undefined;
  maxWidth?: number;
}) {
  if (!text) {
    return (
      <Typography variant="body2" color="text.secondary">
        —
      </Typography>
    );
  }
  return (
    <Tooltip title={text} placement="top-start" arrow enterDelay={250}>
      <Typography
        variant="body2"
        noWrap
        sx={{ maxWidth, overflow: 'hidden', textOverflow: 'ellipsis' }}
      >
        {text}
      </Typography>
    </Tooltip>
  );
}
