import { fileURLToPath } from "node:url"

import { defineConfig } from "vitest/config"

const INTEGRATION = "tests/integration/**/*.test.ts"

export default defineConfig({
  resolve: {
    alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) },
  },
  test: {
    environment: "node",
    coverage: {
      provider: "v8",
      include: ["src/lib/engine/**/*.ts"],
      reporter: ["text", "html"],
    },
    projects: [
      {
        extends: true,
        test: {
          name: "unit",
          include: ["tests/**/*.test.ts"],
          exclude: ["tests/e2e/**", INTEGRATION, "node_modules/**"],
        },
      },
      {
        // Integracioni testovi dele bazu `trening_test` (TRUNCATE): fajlovi jedan po jedan.
        extends: true,
        test: {
          name: "integration",
          include: [INTEGRATION],
          fileParallelism: false,
        },
      },
    ],
  },
})
