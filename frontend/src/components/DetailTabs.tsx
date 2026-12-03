import { useState, type ReactNode } from "react";
import { Box, Paper, Tab, Tabs } from "@mui/material";

export interface DetailTab {
  value: string;
  label: string;
  /** A function receives whether the tab is selected, e.g. to load lazily. */
  content: ReactNode | ((active: boolean) => ReactNode);
}

/** Tabbed lower section of a detail page (Linked records, Comments, …). Inactive panels stay mounted. */
export function DetailTabs({
  tabs,
  ariaLabel,
}: {
  tabs: DetailTab[];
  ariaLabel: string;
}) {
  const [active, setActive] = useState(tabs[0]?.value);
  const current = tabs.some((t) => t.value === active)
    ? active
    : tabs[0]?.value;
  return (
    <Paper sx={{ mt: 2 }}>
      <Tabs
        value={current}
        onChange={(_, value: string) => setActive(value)}
        aria-label={ariaLabel}
        sx={{ borderBottom: 1, borderColor: "divider", px: 2 }}
      >
        {tabs.map((t) => (
          <Tab
            key={t.value}
            value={t.value}
            label={t.label}
            id={`tab-${t.value}`}
            aria-controls={`tabpanel-${t.value}`}
          />
        ))}
      </Tabs>
      {tabs.map((t) => (
        <Box
          key={t.value}
          role="tabpanel"
          id={`tabpanel-${t.value}`}
          aria-labelledby={`tab-${t.value}`}
          hidden={t.value !== current}
          sx={{ p: 3 }}
        >
          {typeof t.content === "function"
            ? t.content(t.value === current)
            : t.content}
        </Box>
      ))}
    </Paper>
  );
}
