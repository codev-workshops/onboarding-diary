"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { Spinner } from "@/components/ui";
import { useAuth } from "./AuthContext";
import { DEFAULT_AFTER_LOGIN } from "./redirect";

/** `/` sends signed-in users to the dashboard and everyone else to the login page. */
export function HomeRedirect() {
  const { status } = useAuth();
  const router = useRouter();

  useEffect(() => {
    if (status !== "loading") router.replace(status === "authenticated" ? DEFAULT_AFTER_LOGIN : "/login");
  }, [status, router]);

  return (
    <div className="flex justify-center py-16">
      <Spinner label="Loading…" data-testid="home-redirecting" />
    </div>
  );
}
