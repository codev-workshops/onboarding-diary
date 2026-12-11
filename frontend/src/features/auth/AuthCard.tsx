import type { ReactNode } from "react";
import { Card } from "@/components/ui";

export function AuthCard({
  title,
  description,
  children,
  footer,
  "data-testid": testId,
}: {
  title: string;
  description?: ReactNode;
  children: ReactNode;
  footer?: ReactNode;
  "data-testid"?: string;
}) {
  return (
    <div className="mx-auto w-full max-w-md" data-testid={testId}>
      <Card>
        <h1 className="text-2xl font-bold">{title}</h1>
        {description ? <p className="text-muted mt-2 text-sm">{description}</p> : null}
        <div className="mt-6">{children}</div>
      </Card>
      {footer ? <div className="text-muted mt-4 flex flex-col items-center gap-2 text-sm">{footer}</div> : null}
    </div>
  );
}

export const linkClasses = "text-primary font-medium hover:underline";
