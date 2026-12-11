import { http, HttpResponse } from "msw";
import { describe, expect, it, vi } from "vitest";
import { MOCK_PASSWORD, mockAccessToken } from "@/mocks/handlers/auth";
import { server } from "@/mocks/server";
import { session } from "@/lib/auth/session";
import { apiClient, publicClient } from "./client";

async function loginTokens() {
  const { data } = await publicClient.POST("/api/v1/auth/login", {
    body: { email: "recruit@onboarding.local", password: MOCK_PASSWORD },
  });
  if (!data) throw new Error("login failed");
  return data;
}

describe("apiClient", () => {
  it("attaches the Bearer token to protected requests", async () => {
    session.save({ accessToken: mockAccessToken(3), refreshToken: "unused" });
    const { data } = await apiClient.GET("/api/v1/auth/me");
    expect(data?.email).toBe("recruit@onboarding.local");
  });

  it("never sends the token to public endpoints", async () => {
    session.save({ accessToken: mockAccessToken(3), refreshToken: "unused" });
    let authorization: string | null = "unset";
    server.use(
      http.get("*/api/health", ({ request }) => {
        authorization = request.headers.get("Authorization");
        return HttpResponse.json({ status: "UP" });
      }),
    );
    await apiClient.GET("/api/health");
    expect(authorization).toBeNull();
  });

  it("does not try to refresh without a session", async () => {
    const { response } = await apiClient.GET("/api/v1/auth/me");
    expect(response.status).toBe(401);
  });

  it("TC-AUTH-010 refreshes once on 401 and retries with the new token", async () => {
    const tokens = await loginTokens();
    session.save({ accessToken: "expired", refreshToken: tokens.refreshToken });
    let refreshCalls = 0;
    server.use(
      http.post("*/api/v1/auth/refresh", () => {
        refreshCalls += 1;
        return HttpResponse.json({ ...tokens, refreshToken: "rotated" });
      }),
    );

    const [first, second] = await Promise.all([apiClient.GET("/api/v1/auth/me"), apiClient.GET("/api/v1/auth/me")]);

    expect(first.data?.email).toBe("recruit@onboarding.local");
    expect(second.data?.email).toBe("recruit@onboarding.local");
    expect(refreshCalls).toBe(1);
    expect(session.getRefreshToken()).toBe("rotated");
    expect(session.getAccessToken()).toBe(tokens.accessToken);
  });

  it("TC-AUTH-010 expires the session when the refresh fails", async () => {
    session.save({ accessToken: "expired", refreshToken: "revoked" });
    const onExpired = vi.fn();
    const unsubscribe = session.onExpired(onExpired);

    const { response, error } = await apiClient.GET("/api/v1/auth/me");

    expect(response.status).toBe(401);
    expect(error).toMatchObject({ status: 401 });
    expect(onExpired).toHaveBeenCalledOnce();
    expect(session.hasTokens()).toBe(false);
    unsubscribe();
  });

  it("expires the session when the refresh request itself errors", async () => {
    session.save({ accessToken: "expired", refreshToken: "any" });
    server.use(http.post("*/api/v1/auth/refresh", () => HttpResponse.error()));
    const { response } = await apiClient.GET("/api/v1/auth/me");
    expect(response.status).toBe(401);
    expect(session.hasTokens()).toBe(false);
  });
});
