import type { NextConfig } from "next";

// Read when `next build`/`next dev` loads this file: rewrites are baked into the build output, so set BACKEND_URL
// at build time (changing it only for `next start` has no effect).
const backendUrl = process.env.BACKEND_URL ?? "http://localhost:8080";

const nextConfig: NextConfig = {
  cacheComponents: true,
  partialPrefetching: true,
  turbopack: {
    // msw/browser exports `node: null`; the SSR pass of the client bundle still resolves the
    // dynamic import in providers.tsx, so point it at the browser build (only executed client-side).
    resolveAlias: {
      "msw/browser": "./node_modules/msw/lib/browser/index.js",
    },
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${backendUrl}/api/:path*` }];
  },
};

export default nextConfig;
