/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
  theme: {
    extend: {
      colors: {
        // Pitch green — sports-adjacent without being a stock template blue.
        brand: {
          50: '#eefdf3',
          100: '#d6f9e2',
          200: '#b0f1ca',
          300: '#7be4ab',
          400: '#41cf86',
          500: '#1cb56a',
          600: '#0f9255',
          700: '#0d7546',
          800: '#0e5c39',
          900: '#0d4c31',
        },
      },
    },
  },
  plugins: [],
}
