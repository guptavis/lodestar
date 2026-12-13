import type { Config } from "tailwindcss";

const config: Config = {
  content: ["./src/**/*.{js,ts,jsx,tsx,mdx}"],
  theme: {
    extend: {
      fontFamily: {
        sans: ["var(--font-inter)", "system-ui", "-apple-system", "sans-serif"],
      },
      colors: {
        brand: {
          50: "#eef1fb",
          100: "#dde4f7",
          200: "#bcc9ee",
          300: "#93a5e0",
          400: "#6b80cf",
          500: "#4c62bd",
          600: "#34439c",
          700: "#2c367c",
          800: "#272f64",
          900: "#1e2447",
          950: "#161a33",
        },
        gold: {
          50: "#fbf7ec",
          100: "#f6eed2",
          200: "#eddda1",
          300: "#e6c76c",
          400: "#e3b04d",
          500: "#c8902f",
          600: "#a87322",
          700: "#87571d",
        },
      },
    },
  },
  plugins: [],
};

export default config;
