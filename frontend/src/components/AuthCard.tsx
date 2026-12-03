import React from 'react';
import { Box, Paper, Stack, Typography } from '@mui/material';

/** Centered card used by the signed-out screens (sign-in steps, password reset, email verification). */
export function AuthCard({
  title,
  subtitle,
  maxWidth = 420,
  children,
}: {
  title: string;
  subtitle?: React.ReactNode;
  maxWidth?: number;
  children: React.ReactNode;
}) {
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
      <Paper sx={{ width: '100%', maxWidth, p: 4 }}>
        <Stack spacing={2.5}>
          <Box>
            <Typography variant="h5" color="primary" gutterBottom>
              Onboarding Diary
            </Typography>
            <Typography variant="h6" component="h1">
              {title}
            </Typography>
            {subtitle && (
              <Typography variant="body2" color="text.secondary">
                {subtitle}
              </Typography>
            )}
          </Box>
          {children}
        </Stack>
      </Paper>
    </Box>
  );
}
