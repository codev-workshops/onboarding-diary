import { Chip, Stack } from '@mui/material';

export function InactiveChip() {
  return <Chip label="Inactive" size="small" variant="outlined" sx={{ height: 20, fontSize: 11 }} />;
}

/** Department / category name with an *Inactive* chip when the item is deactivated. */
export function ReferenceOption({ name, active }: { name: string; active?: boolean }) {
  if (active !== false) {
    return <>{name}</>;
  }
  return (
    <Stack direction="row" spacing={1} alignItems="center" component="span">
      <span>{name}</span>
      <InactiveChip />
    </Stack>
  );
}
