import { Box, Button, MenuItem, Select, Stack, Typography } from '@mui/material';

interface TablePaginationBarProps {
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  onPageChange: (nextPage: number) => void;
  onSizeChange: (nextSize: number) => void;
}

export function TablePaginationBar({
  page,
  size,
  totalElements,
  totalPages,
  onPageChange,
  onSizeChange,
}: TablePaginationBarProps) {
  const from = totalElements === 0 ? 0 : page * size + 1;
  const to = Math.min((page + 1) * size, totalElements);

  return (
    <Box
      sx={{
        display: 'flex',
        flexWrap: 'wrap',
        alignItems: 'center',
        justifyContent: 'space-between',
        gap: 1.5,
        px: 2,
        py: 1.25,
        borderTop: 1,
        borderColor: 'divider',
      }}
    >
      <Stack direction="row" spacing={1} alignItems="center">
        <Typography variant="caption" color="text.secondary">
          Rows per page:
        </Typography>
        <Select
          size="small"
          value={size}
          onChange={(e) => onSizeChange(Number(e.target.value))}
          sx={{ fontSize: '0.8rem', height: 28 }}
          aria-label="Rows per page"
        >
          {[10, 20, 50].map((opt) => (
            <MenuItem key={opt} value={opt}>
              {opt}
            </MenuItem>
          ))}
        </Select>
      </Stack>

      <Stack direction="row" spacing={1.5} alignItems="center">
        <Typography variant="caption" color="text.secondary">
          {from}–{to} of {totalElements}
        </Typography>
        <Button
          size="small"
          variant="outlined"
          disabled={page <= 0}
          onClick={() => onPageChange(page - 1)}
        >
          Previous
        </Button>
        <Button
          size="small"
          variant="outlined"
          disabled={totalPages === 0 || page + 1 >= totalPages}
          onClick={() => onPageChange(page + 1)}
        >
          Next
        </Button>
      </Stack>
    </Box>
  );
}
