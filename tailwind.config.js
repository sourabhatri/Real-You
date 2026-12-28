/** @type {import('tailwindcss').Config} */
export default {
  darkMode: 'class',
  content: [
    './index.html',
    './src/**/*.{js,ts,jsx,tsx,html}'
  ],
  theme: {
    extend: {
      fontFamily: {
        sans: ['Inter', 'system-ui', 'sans-serif'],
      },
      colors: {
        pulse: {
          bg: '#0b0d17',
          surface: '#141829',
          card: '#1b2038',
          elevated: '#232946',
          border: '#2a3154',
          violet: '#7c3aed',
          violetLight: '#8b5cf6',
          indigo: '#6366f1',
          emerald: '#10b981',
          rose: '#f43f5e',
          amber: '#f59e0b',
        }
      }
    }
  },
  plugins: [],
};
