import globals from "globals";
import importPlugin from "eslint-plugin-import";
import reactPlugin from "eslint-plugin-react";
import hooksPlugin from "eslint-plugin-react-hooks";
import jsxA11yPlugin from "eslint-plugin-jsx-a11y";
import typescriptParser from "@typescript-eslint/parser";
import typescriptPlugin from "@typescript-eslint/eslint-plugin";
import prettierConfig from "eslint-config-prettier";
import { packageBoundariesConfig } from "./eslint-rules/package-boundaries.mjs";
import { copyrightHeaderConfig } from "./eslint-rules/copyright-header.mjs";
import { browserPlatformConfig } from "./eslint-rules/browser-platform.mjs";
import { gebruikerstekstConfig } from "./eslint-rules/gebruikerstekst.mjs";

const reactRule = {
  "react/react-in-jsx-scope": "off",
  "react-hooks/exhaustive-deps": "error",
};

export default [
  {
    ignores: [
      "**/node_modules/",
      "**/build/",
      "**/dist/",
      "**/coverage/",
      "**/generated/",
    ],
  },
  {
    languageOptions: {
      ecmaVersion: 2020,
      sourceType: "module",
      globals: {
        ...globals.browser,
        ...globals.node,
      },
    },
  },
  {
    files: ["**/*.js", "**/*.jsx", "**/*.mjs"],
    plugins: {
      import: importPlugin,
      react: reactPlugin,
      "react-hooks": hooksPlugin,
      "jsx-a11y": jsxA11yPlugin,
    },
    settings: {
      react: {
        version: "detect",
      },
    },
    rules: {
      ...jsxA11yPlugin.configs.strict.rules,
      ...reactPlugin.configs.recommended.rules,
      ...hooksPlugin.configs.recommended.rules,
      ...reactRule,
    },
  },
  {
    files: ["**/*.ts", "**/*.tsx"],
    plugins: {
      "@typescript-eslint": typescriptPlugin,
      import: importPlugin,
      react: reactPlugin,
      "react-hooks": hooksPlugin,
      "jsx-a11y": jsxA11yPlugin,
    },
    languageOptions: {
      parser: typescriptParser,
    },
    settings: {
      react: {
        version: "detect",
      },
    },
    rules: {
      ...jsxA11yPlugin.configs.strict.rules,
      ...reactPlugin.configs.recommended.rules,
      ...hooksPlugin.configs.recommended.rules,
      ...typescriptPlugin.configs.recommended.rules,
      ...reactRule,
    },
  },
  {
    files: ["packages/user-interface/src/components/formio/**/*.{ts,tsx}"],
    rules: {
      // Disable the rule inside this folder
      "@typescript-eslint/no-explicit-any": "off",
    },
  },
  {
    // ADR 0028 (P-15 proportionele controles): een fout gaat via useModuleQuery naar de gebruiker, niet naar de console.
    files: ["packages/user-interface/src/**/*.{ts,tsx}"],
    ignores: ["packages/user-interface/src/tests/**"],
    rules: {
      "no-console": "error",
    },
  },
  // Package boundaries (import/no-internal-modules), see eslint-rules/package-boundaries.mjs
  ...packageBoundariesConfig,
  // Browserplatform-poort (geen kale fetch/XMLHttpRequest, geen browseropslag),
  // see eslint-rules/browser-platform.mjs
  ...browserPlatformConfig,
  // Geen letterlijke gebruikerstekst in JSX, see eslint-rules/gebruikerstekst.mjs
  ...gebruikerstekstConfig,
  // Copyright headers (ADR 0015), see eslint-rules/copyright-header.mjs
  ...copyrightHeaderConfig(),
  prettierConfig,
];
