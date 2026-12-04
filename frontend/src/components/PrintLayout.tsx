import type { ReactNode } from 'react';
import { Box } from '@mui/material';

/**
 * Wraps printable report content in a semantic table whose `<thead>` repeats on
 * every printed page (Architecture 23.9 / V3RPT-01).
 */
export function PrintLayout({
  header,
  children,
}: {
  header: ReactNode;
  children: ReactNode;
}) {
  return (
    <Box component="table" className="print-layout">
      <thead>
        <tr>
          <th>{header}</th>
        </tr>
      </thead>
      <tbody>
        <tr>
          <td>{children}</td>
        </tr>
      </tbody>
    </Box>
  );
}
