/**
 * PINKOK 디자인 토큰 (Figma Make 웹 디자인의 @theme 값을 그대로 옮김)
 * NativeWind v4 + Tailwind v3
 * @type {import('tailwindcss').Config}
 */
const plugin = require('tailwindcss/plugin');

/**
 * 본문 폰트는 Pretendard 하나로 통일한다.
 *
 * 전에는 Plus Jakarta Sans 를 썼는데 그 폰트에는 한글이 없다. 그래서 한글만
 * 기기 기본 폰트로 떨어졌고, 기기마다(삼성·구글·LG) 글씨체가 달라 보였다.
 * 게다가 아래 fontWeight: '400' 때문에 그 기본 폰트는 굵게 쓸 수도 없었다.
 * Pretendard 는 한글과 라틴 문자를 모두 갖고 있어 한 벌로 끝난다.
 *
 * RN Android 는 굵기마다 폰트 파일이 따로 필요해서 font-* 유틸을 "굵기별 폰트 + 일반 굵기"로 바꿔 준다.
 * fontWeight 를 400 으로 두는 건 굵은 폰트 위에 안드로이드가 한 번 더 굵게 덧칠하는 걸 막기 위해서다.
 * 웹이 불러오는 굵기는 500~800 뿐이라 font-black(900)은 웹처럼 ExtraBold 로 보인다.
 */
const body = (name) => ({fontFamily: name, fontWeight: '400'});

module.exports = {
  content: ['./App.{js,jsx,ts,tsx}', './src/**/*.{js,jsx,ts,tsx}'],
  presets: [require('nativewind/preset')],
  theme: {
    extend: {
      colors: {
        'mint-primary': '#56EADD',
        'mint-dark': '#50E6DC',
        'mint-deep': '#115E59',
        'mint-wash': '#B4FAF0',
        'mint-soft': '#82F0DC',
        'mint-accent': '#FF5A87',
        'mint-yellow': '#FFC837',
        surface: '#FFFFFF',
        ink: '#1E293B',
        muted: '#64748B',
        line: '#E2E8F0',
        danger: '#EF4444',
        disabled: '#CBD5E1',
        kakao: '#FDE047',
        'kakao-ink': '#0F172A',
        'app-backdrop': '#020617',
        device: '#1E293B',
        'pixel-navy': '#172554',
        'sky-primary': '#38BDF8',
        'sky-soft': '#A5F3FC',
        'sky-border': '#0E7490',
        'auth-canvas': '#B4FAF0',
        cloud: '#FFFFFF',
        'cloud-shadow': '#CFFAFE',
        sun: '#FDE047',
        ocean: '#06B6D4',
        'ocean-light': '#A5F3FC',
        'hill-far': '#14B8A6',
        hill: '#047857',
        sand: '#FDE68A',
        'tree-dark': '#065F46',
        trunk: '#92400E',
      },
      fontFamily: {
        // Press Start 2P (웹과 동일한 픽셀 폰트). 한글은 시스템 폰트로 자동 대체돼요.
        pixel: ['PressStart2P-Regular'],
      },
      borderWidth: {
        3: '3px',
      },
      borderRadius: {
        xs: '2px',
      },
      spacing: {
        6.5: '1.625rem',
        13: '3.25rem',
      },
      flex: {
        2: '2 2 0%',
      },
    },
  },
  plugins: [
    plugin(({addUtilities}) => {
      addUtilities({
        '.font-normal': body('Pretendard-Medium'),
        '.font-medium': body('Pretendard-Medium'),
        '.font-semibold': body('Pretendard-SemiBold'),
        '.font-bold': body('Pretendard-Bold'),
        '.font-extrabold': body('Pretendard-ExtraBold'),
        '.font-black': body('Pretendard-ExtraBold'),
      });
    }),
  ],
};
