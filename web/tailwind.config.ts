import type { Config } from "tailwindcss";

const config: Config = {
  content: ["./src/**/*.{js,ts,jsx,tsx,mdx}"],
  theme: {
    extend: {
      fontFamily: {
        sans: ["var(--font-inter)", "system-ui", "-apple-system", "sans-serif"],
        serif: ["var(--font-fraunces)", "Georgia", "serif"],
      },
      colors: {
        brand: {
          50: "#eef1f8",
          100: "#dde3f2",
          200: "#bcc7e5",
          300: "#94a5d4",
          400: "#6b81bf",
          500: "#4c63a8",
          600: "#3b4d8c",
          700: "#313e71",
          800: "#2a335c",
          900: "#232a49",
          950: "#171c33",
        },
        gold: {
          50: "#fbf6ec",
          100: "#f6ead0",
          200: "#ecd49e",
          300: "#e2bc67",
          400: "#d9a841",
          500: "#c78c2c",
          600: "#a86f22",
          700: "#87551d",
        },
      },
      boxShadow: {
        card: "0 1px 2px rgba(23, 25, 40, 0.05), 0 4px 16px rgba(23, 25, 40, 0.06)",
        "card-hover":
          "0 2px 4px rgba(23, 25, 40, 0.05), 0 14px 32px rgba(23, 25, 40, 0.12)",
      },
      borderRadius: {
        "2xl": "1rem",
      },
    },
  },
  plugins: [],
};

export default config;
