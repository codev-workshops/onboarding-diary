"use client";

import { Badge, Button, Card } from "@/components/ui";
import { useHealth } from "./useHealth";

export function ApiStatusCard() {
  const { data, isPending, isError, refetch } = useHealth();

  return (
    <Card data-testid="api-status-card">
      <h2 className="text-lg font-semibold">API status</h2>
      <div className="mt-3 flex items-center gap-3" aria-live="polite">
        {isPending ? (
          <Badge data-testid="api-status" tone="neutral">
            Checking…
          </Badge>
        ) : isError ? (
          <>
            <Badge data-testid="api-status" tone="danger">
              Unavailable
            </Badge>
            <Button variant="secondary" onClick={() => refetch()} data-testid="api-status-retry">
              Retry
            </Button>
          </>
        ) : (
          <Badge data-testid="api-status" tone="success">
            {data.status}
          </Badge>
        )}
      </div>
    </Card>
  );
}
