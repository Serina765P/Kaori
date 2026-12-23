// Kaori 配色生成器：Material 3 Expressive（2025 spec · SchemeTonalSpot）→ Kotlin ColorScheme。
//
// 生成 Compose Multiplatform 无 XML 耦合的柔和色调主题定义。
// 完整 ColorScheme（48 个角色，含 fixed 色组、surface 容器与 inverse 角色）：
//   1. 13 套色相锚点保持 AGENTS.md 约定：Periwinkle(269, 默认) … Lilac(302)；
//   2. 主填充面（primaryFixedDim）默认按最大 sRGB 通道 ≈ 242 对齐，并限制彩度，保证淡雅；
//   3. 浅/深中性色板彩度按 surfaceContainer / surfaceContainerHigh 的通道差反解；
//   4. 浅色正文、次要文字与细描边压到更稳的明度；
//   5. 错误色固定 M3 基线档位，避免 2025 spec 的饱和红容器跳出淡雅风格；
//   6. AMOLED 纯黑覆层固定 #000000 页面 / #171717 卡片 / #101010 内嵌 / #1F1F1F 模态。
//
// 用户指定的皮肤主色（HCT 色相与锚点接近，作为品牌色融入）：
//   Periwinkle ← #274079（HCT H269.9，正好命中 269；浅色 primary 直接用该色）
//   Iris      ← #7278A8（固定填充面）
//   Sky       ← #788BC5（固定填充面）
//   Lagoon    ← #6BB6B0（固定填充面）
//   Coral     ← #F19591（固定填充面）
//   Sakura    ← #F1BECB（固定填充面）
// 每套色相的 SchemeTonalSpot 仍以 AGENTS 规定的整数色相生成，避免 13 套互相串色。
//
// 用法：npm install 后执行 `npm run generate`；`npm run check` 只做差异与对比度校验。
import { register } from 'node:module';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

register(
  'data:text/javascript,' +
    encodeURIComponent(`
  export async function resolve(specifier, context, nextResolve) {
    try { return await nextResolve(specifier, context); }
    catch (error) {
      if (error.code === 'ERR_MODULE_NOT_FOUND' && /^\\.{1,2}\\//.test(specifier) && !/\\.[cm]?js$/.test(specifier)) {
        return nextResolve(specifier + '.js', context);
      }
      throw error;
    }
  }`),
  import.meta.url,
);

const { Hct, TonalPalette, DynamicScheme, SchemeTonalSpot, MaterialDynamicColors, Variant } =
  await import('@material/material-color-utilities');

const HERE = dirname(fileURLToPath(import.meta.url));
const OUTPUT = join(
  HERE,
  '..',
  '..',
  'shared',
  'src',
  'commonMain',
  'kotlin',
  'com',
  'kaori',
  'shared',
  'theme',
  'generated',
  'KaoriPalettes.kt',
);

// ---------------------------------------------------------------------------------------------
// 设计旋钮

const TINT_LIGHT = 8;
const TINT_DARK = 3;
const NEUTRAL_VARIANT_RATIO = 8.5 / 5;
const LIGHT_ON_SURFACE_TONE = 10;
const LIGHT_ON_SURFACE_VARIANT_TONE = 30;
const LIGHT_OUTLINE_VARIANT_TONE = 80;
const FILL_CHROMA_CAP = 30;
const FILL_TONE_CAP = 87;
const FILL_TARGET_CHANNEL = 242;

const ERROR_ROLES = {
  light: {
    error: 0xffba1a1a,
    onError: 0xffffffff,
    errorContainer: 0xffffdad6,
    onErrorContainer: 0xff93000a,
  },
  dark: {
    error: 0xffffb4ab,
    onError: 0xff690005,
    errorContainer: 0xff93000a,
    onErrorContainer: 0xffffdad6,
  },
};

// 顺序与 KaoriPaletteId 一致：默认方案居首，之后沿色相环由冷到暖排到紫色收尾。
// seedChroma 来自用户指定皮肤色的 HCT 彩度（缺省 32），色相仍以锚点为准。
const SCHEMES = [
  {
    id: 'Periwinkle',
    localizedName: '长春花',
    hue: 269,
    seedChroma: 39.1,
    brandColor: '#274079',
    lightPrimary: '#274079',
  },
  { id: 'Iris', localizedName: '鸢尾', hue: 252, seedChroma: 30.9, fillColor: '#7278A8' },
  { id: 'Sky', localizedName: '晴空', hue: 228, seedChroma: 36.7, fillColor: '#788BC5' },
  { id: 'Lagoon', localizedName: '浅湾', hue: 202, seedChroma: 33.3, fillColor: '#6BB6B0' },
  { id: 'Seafoam', localizedName: '海沫', hue: 178 },
  { id: 'Mint', localizedName: '薄荷', hue: 152 },
  { id: 'Matcha', localizedName: '抹茶', hue: 125 },
  { id: 'Sand', localizedName: '暖沙', hue: 90 },
  { id: 'Apricot', localizedName: '杏黄', hue: 62 },
  { id: 'Coral', localizedName: '珊瑚', hue: 32, seedChroma: 38.5, fillColor: '#F19591' },
  { id: 'Sakura', localizedName: '樱粉', hue: 5, seedChroma: 21.5, fillColor: '#F1BECB' },
  { id: 'Orchid', localizedName: '兰紫', hue: 332 },
  { id: 'Lilac', localizedName: '丁香', hue: 302 },
];

// 48 个 Material 3 ColorScheme 角色，与生成文件中的命名参数一一对应。
const ROLE_NAMES = [
  'primary', 'onPrimary', 'primaryContainer', 'onPrimaryContainer', 'inversePrimary',
  'secondary', 'onSecondary', 'secondaryContainer', 'onSecondaryContainer',
  'tertiary', 'onTertiary', 'tertiaryContainer', 'onTertiaryContainer',
  'background', 'onBackground',
  'surface', 'onSurface', 'surfaceVariant', 'onSurfaceVariant', 'surfaceTint',
  'inverseSurface', 'inverseOnSurface',
  'error', 'onError', 'errorContainer', 'onErrorContainer',
  'outline', 'outlineVariant', 'scrim',
  'surfaceBright', 'surfaceDim',
  'surfaceContainer', 'surfaceContainerHigh', 'surfaceContainerHighest',
  'surfaceContainerLow', 'surfaceContainerLowest',
  'primaryFixed', 'primaryFixedDim', 'onPrimaryFixed', 'onPrimaryFixedVariant',
  'secondaryFixed', 'secondaryFixedDim', 'onSecondaryFixed', 'onSecondaryFixedVariant',
  'tertiaryFixed', 'tertiaryFixedDim', 'onTertiaryFixed', 'onTertiaryFixedVariant',
];
const FIXED_ROLE_NAMES = ROLE_NAMES.filter((name) => /Fixed/.test(name));

const AMOLED_OVERLAY = {
  background: 0xff000000,
  surface: 0xff000000,
  surfaceDim: 0xff000000,
  surfaceBright: 0xff1f1f1f,
  surfaceContainerLowest: 0xff000000,
  surfaceContainerLow: 0xff0a0a0a,
  surfaceContainer: 0xff101010,
  surfaceContainerHigh: 0xff171717,
  surfaceContainerHighest: 0xff1f1f1f,
};

// ---------------------------------------------------------------------------------------------
// HCT 工具

const hex = (argb) => '#' + (argb & 0xffffff).toString(16).toUpperCase().padStart(6, '0');
const hexUInt = (argb) => '0xFF' + (argb & 0xffffff).toString(16).toUpperCase().padStart(6, '0');
const fromHex = (value) => 0xff000000 | parseInt(value.replace('#', ''), 16);
const channels = (argb) => [(argb >> 16) & 255, (argb >> 8) & 255, argb & 255];
const spread = (argb) => Math.max(...channels(argb)) - Math.min(...channels(argb));

function maxChroma(hue, tone) {
  let lo = 0;
  let hi = 130;
  for (let i = 0; i < 22; i++) {
    const mid = (lo + hi) / 2;
    if (Hct.from(hue, mid, tone).chroma >= mid - 0.35) lo = mid;
    else hi = mid;
  }
  return lo;
}

function color(hue, chroma, tone) {
  return Hct.from(hue, Math.min(chroma, 0.92 * maxChroma(hue, tone)), tone).toInt();
}

function fillToneChroma(hue) {
  for (let tone10 = 780; tone10 <= FILL_TONE_CAP * 10; tone10++) {
    const tone = tone10 / 10;
    const chroma = Math.min(FILL_CHROMA_CAP, 0.92 * maxChroma(hue, tone));
    if (Math.max(...channels(Hct.from(hue, chroma, tone).toInt())) >= FILL_TARGET_CHANNEL) return [tone, chroma];
  }
  return [FILL_TONE_CAP, Math.min(FILL_CHROMA_CAP, 0.92 * maxChroma(hue, FILL_TONE_CAP))];
}

function primaryFixedRoles(spec, lightScheme) {
  if (spec.fillColor) {
    const fill = fromHex(spec.fillColor);
    const hct = Hct.fromInt(fill);
    // 用户指定的中等明度填充色：搭配近黑墨色，保证 >= 4.5:1；primaryFixed 用更淡一档。
    return {
      primaryFixed: color(spec.hue, Math.min(hct.chroma * 0.85, 26), Math.min(92, hct.tone + 9)),
      primaryFixedDim: fill,
      onPrimaryFixed: color(spec.hue, 18, 3),
      onPrimaryFixedVariant: color(spec.hue, 20, 20),
    };
  }
  const [tone, chroma] = fillToneChroma(spec.hue);
  return {
    primaryFixed: color(spec.hue, 14, Math.min(94, tone + 6)),
    primaryFixedDim: color(spec.hue, chroma, tone),
    onPrimaryFixed: color(spec.hue, 20, 14),
    onPrimaryFixedVariant: color(spec.hue, 22, 32),
  };
}

function officialScheme(spec, isDark) {
  const seed = Hct.from(spec.hue, spec.seedChroma ?? 32, 50);
  return new SchemeTonalSpot(seed, isDark, 0, '2025', 'phone');
}

function readRoles(scheme) {
  return Object.fromEntries(ROLE_NAMES.map((name) => [name, MaterialDynamicColors[name].getArgb(scheme)]));
}

function schemeWithNeutralChroma(official, hue, neutralChroma) {
  return new DynamicScheme({
    sourceColorHct: official.sourceColorHct,
    variant: Variant.TONAL_SPOT,
    contrastLevel: 0,
    isDark: official.isDark,
    platform: 'phone',
    specVersion: '2025',
    primaryPalette: official.primaryPalette,
    secondaryPalette: official.secondaryPalette,
    tertiaryPalette: official.tertiaryPalette,
    errorPalette: official.errorPalette,
    neutralPalette: TonalPalette.fromHueAndChroma(hue, neutralChroma),
    neutralVariantPalette: TonalPalette.fromHueAndChroma(hue, neutralChroma * NEUTRAL_VARIANT_RATIO),
  });
}

function solveNeutralChroma(official, hue, target) {
  const role = official.isDark
    ? MaterialDynamicColors.surfaceContainerHigh
    : MaterialDynamicColors.surfaceContainer;
  let lo = 0;
  let hi = 40;
  for (let i = 0; i < 24; i++) {
    const mid = (lo + hi) / 2;
    if (spread(role.getArgb(schemeWithNeutralChroma(official, hue, mid))) < target) lo = mid;
    else hi = mid;
  }
  return hi;
}

function appScheme(spec, isDark) {
  if (Hct.isYellow(spec.hue)) {
    throw new Error(`色相 ${spec.hue} 落在 2025 spec 的黄色分支，表面档位会不稳，请换色相`);
  }
  const official = officialScheme(spec, isDark);
  const neutralChroma = solveNeutralChroma(official, spec.hue, isDark ? TINT_DARK : TINT_LIGHT);
  const roles = readRoles(schemeWithNeutralChroma(official, spec.hue, neutralChroma));
  if (!isDark) {
    const ink = (tone) => Hct.from(spec.hue, neutralChroma * 1.7, tone).toInt();
    roles.onSurface = roles.onBackground = ink(LIGHT_ON_SURFACE_TONE);
    roles.onSurfaceVariant = ink(LIGHT_ON_SURFACE_VARIANT_TONE);
    roles.outlineVariant = Hct.from(spec.hue, neutralChroma * NEUTRAL_VARIANT_RATIO, LIGHT_OUTLINE_VARIANT_TONE).toInt();
    if (spec.lightPrimary) {
      const primary = fromHex(spec.lightPrimary);
      roles.primary = primary;
      roles.onPrimary = 0xffffffff;
      roles.surfaceTint = primary;
    }
  }
  roles.surfaceTint = roles.primary;
  roles.scrim = 0xff000000;
  return { ...roles, ...(isDark ? ERROR_ROLES.dark : ERROR_ROLES.light) };
}

function buildPair(spec) {
  const light = appScheme(spec, false);
  const dark = appScheme(spec, true);
  const fixed = {
    ...Object.fromEntries(FIXED_ROLE_NAMES.map((name) => [name, light[name]])),
    ...primaryFixedRoles(spec, light),
  };
  const amoled = { ...dark, ...AMOLED_OVERLAY };
  return {
    light: { ...light, ...fixed },
    dark: { ...dark, ...fixed },
    amoled: { ...amoled, ...fixed },
  };
}

// ---------------------------------------------------------------------------------------------
// 对比度自检（WCAG 2.x 相对亮度）

function linear(channel) {
  const value = channel / 255;
  return value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
}

function luminance(argb) {
  const [r, g, b] = channels(argb).map(linear);
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

function contrast(foreground, background) {
  const a = luminance(foreground);
  const b = luminance(background);
  return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
}

const CONTRAST_RULES = [
  ['primary', 'onPrimary', 4.5],
  ['primaryContainer', 'onPrimaryContainer', 4.5],
  ['secondary', 'onSecondary', 4.5],
  ['secondaryContainer', 'onSecondaryContainer', 4.5],
  ['tertiary', 'onTertiary', 4.5],
  ['tertiaryContainer', 'onTertiaryContainer', 4.5],
  ['error', 'onError', 4.5],
  ['errorContainer', 'onErrorContainer', 4.5],
  ['surface', 'onSurface', 4.5],
  ['surfaceBright', 'onSurface', 4.5],
  ['surfaceContainer', 'onSurface', 4.5],
  ['surfaceContainerHigh', 'onSurface', 4.5],
  ['surfaceContainerHighest', 'onSurface', 4.5],
  ['surfaceContainer', 'onSurfaceVariant', 4.5],
  ['surfaceContainerHigh', 'onSurfaceVariant', 4.5],
  ['surfaceBright', 'onSurfaceVariant', 4.5],
  ['surfaceBright', 'outline', 3.0],
  ['surfaceContainerHigh', 'outline', 3.0],
  ['primaryFixed', 'onPrimaryFixed', 4.5],
  ['primaryFixedDim', 'onPrimaryFixed', 4.5],
];

function checkContrast(pairs) {
  const failures = [];
  const worst = new Map(CONTRAST_RULES.map(([bg, fg]) => [`${bg}/${fg}`, { ratio: Infinity, where: '' }]));
  for (const spec of SCHEMES) {
    const pair = pairs.get(spec.id);
    for (const mode of ['light', 'dark', 'amoled']) {
      const roles = pair[mode];
      for (const [bgName, fgName, minimum] of CONTRAST_RULES) {
        const ratio = contrast(roles[fgName], roles[bgName]);
        const key = `${bgName}/${fgName}`;
        const entry = worst.get(key);
        if (ratio < entry.ratio) worst.set(key, { ratio, where: `${spec.id}.${mode}` });
        if (ratio + 1e-9 < minimum) {
          failures.push(`${spec.id}.${mode} ${bgName}/${fgName} = ${ratio.toFixed(2)} < ${minimum}`);
        }
      }
    }
  }
  return { failures, worst };
}

// ---------------------------------------------------------------------------------------------
// Kotlin 输出

function schemeCall(roles, indent = '        ') {
  const lines = ROLE_NAMES.map((name) => `${indent}    ${name} = Color(${hexUInt(roles[name])}),`);
  return ['scheme(', ...lines, `${indent})`].join('\n');
}

function buildKotlin(pairs) {
  const out = [];
  out.push('// 本文件由 tools/theme-gen/gen-themes.mjs 生成，请勿手改。');
  out.push('// 基线：Material 3 Expressive · 2025 spec SchemeTonalSpot（phone），13 套色相锚点。');
  out.push('package com.kaori.shared.theme.generated');
  out.push('');
  out.push('import androidx.compose.material3.ColorScheme');
  out.push('import androidx.compose.ui.graphics.Color');
  out.push('');
  out.push('enum class KaoriPaletteId(val displayName: String, val localizedName: String) {');
  for (const spec of SCHEMES) out.push(`    ${spec.id}("${spec.id}", "${spec.localizedName}"),`);
  out.push('}');
  out.push('');
  out.push('data class KaoriPalette(');
  out.push('    val id: KaoriPaletteId,');
  out.push('    val hue: Int,');
  out.push('    val brandColor: Color?,');
  out.push('    val light: ColorScheme,');
  out.push('    val dark: ColorScheme,');
  out.push('    val amoled: ColorScheme,');
  out.push(') {');
  out.push('    val displayName: String get() = id.displayName');
  out.push('    val localizedName: String get() = id.localizedName');
  out.push('}');
  out.push('');
  out.push('object KaoriPalettes {');
  for (const spec of SCHEMES) {
    const pair = pairs.get(spec.id);
    out.push(`    private val ${spec.id.toLowerCase()}: KaoriPalette = palette(`);
    out.push(`        id = KaoriPaletteId.${spec.id},`);
    out.push(`        hue = ${spec.hue},`);
    out.push(`        brandColor = ${spec.brandColor ? `Color(${hexUInt(fromHex(spec.brandColor))})` : 'null'},`);
    out.push('        light = ' + schemeCall(pair.light, '        ') + ',');
    out.push('        dark = ' + schemeCall(pair.dark, '        ') + ',');
    out.push('    )');
    out.push('');
  }
  out.push('    val all: List<KaoriPalette> = listOf(');
  for (const spec of SCHEMES) out.push(`        ${spec.id.toLowerCase()},`);
  out.push('    )');
  out.push('');
  out.push('    val default: KaoriPalette get() = periwinkle');
  out.push('    val defaultId: KaoriPaletteId get() = KaoriPaletteId.Periwinkle');
  out.push('');
  out.push('    fun byId(id: KaoriPaletteId): KaoriPalette = all.first { it.id == id }');
  out.push('');
  out.push('    private fun palette(');
  out.push('        id: KaoriPaletteId,');
  out.push('        hue: Int,');
  out.push('        brandColor: Color?,');
  out.push('        light: ColorScheme,');
  out.push('        dark: ColorScheme,');
  out.push('    ): KaoriPalette = KaoriPalette(');
  out.push('        id = id,');
  out.push('        hue = hue,');
  out.push('        brandColor = brandColor,');
  out.push('        light = light,');
  out.push('        dark = dark,');
  out.push('        amoled = pureBlackOverlay(dark),');
  out.push('    )');
  out.push('');
  out.push('    private fun scheme(');
  out.push('        primary: Color,');
  out.push('        onPrimary: Color,');
  out.push('        primaryContainer: Color,');
  out.push('        onPrimaryContainer: Color,');
  out.push('        inversePrimary: Color,');
  out.push('        secondary: Color,');
  out.push('        onSecondary: Color,');
  out.push('        secondaryContainer: Color,');
  out.push('        onSecondaryContainer: Color,');
  out.push('        tertiary: Color,');
  out.push('        onTertiary: Color,');
  out.push('        tertiaryContainer: Color,');
  out.push('        onTertiaryContainer: Color,');
  out.push('        background: Color,');
  out.push('        onBackground: Color,');
  out.push('        surface: Color,');
  out.push('        onSurface: Color,');
  out.push('        surfaceVariant: Color,');
  out.push('        onSurfaceVariant: Color,');
  out.push('        surfaceTint: Color,');
  out.push('        inverseSurface: Color,');
  out.push('        inverseOnSurface: Color,');
  out.push('        error: Color,');
  out.push('        onError: Color,');
  out.push('        errorContainer: Color,');
  out.push('        onErrorContainer: Color,');
  out.push('        outline: Color,');
  out.push('        outlineVariant: Color,');
  out.push('        scrim: Color,');
  out.push('        surfaceBright: Color,');
  out.push('        surfaceDim: Color,');
  out.push('        surfaceContainer: Color,');
  out.push('        surfaceContainerHigh: Color,');
  out.push('        surfaceContainerHighest: Color,');
  out.push('        surfaceContainerLow: Color,');
  out.push('        surfaceContainerLowest: Color,');
  out.push('        primaryFixed: Color,');
  out.push('        primaryFixedDim: Color,');
  out.push('        onPrimaryFixed: Color,');
  out.push('        onPrimaryFixedVariant: Color,');
  out.push('        secondaryFixed: Color,');
  out.push('        secondaryFixedDim: Color,');
  out.push('        onSecondaryFixed: Color,');
  out.push('        onSecondaryFixedVariant: Color,');
  out.push('        tertiaryFixed: Color,');
  out.push('        tertiaryFixedDim: Color,');
  out.push('        onTertiaryFixed: Color,');
  out.push('        onTertiaryFixedVariant: Color,');
  out.push('    ): ColorScheme = ColorScheme(');
  for (let i = 0; i < ROLE_NAMES.length; i++) {
    const name = ROLE_NAMES[i];
    const comma = i === ROLE_NAMES.length - 1 ? '' : ',';
    out.push(`        ${name} = ${name}${comma}`);
  }
  out.push('    )');
  out.push('');
  out.push('    fun pureBlackOverlay(base: ColorScheme): ColorScheme = base.copy(');
  const entries = Object.entries(AMOLED_OVERLAY);
  entries.forEach(([name, argb], index) => {
    out.push(`        ${name} = Color(${hexUInt(argb)})${index === entries.length - 1 ? '' : ','}`);
  });
  out.push('    )');
  out.push('}');
  out.push('');
  return out.join('\n');
}

// ---------------------------------------------------------------------------------------------
// 运行

const pairs = new Map(SCHEMES.map((spec) => [spec.id, buildPair(spec)]));
const kotlin = buildKotlin(pairs);
const { failures, worst } = checkContrast(pairs);

console.log('Kaori 配色对比度自检（最差组合，WCAG 2.x）：');
for (const [key, { ratio, where }] of worst) {
  console.log(`  ${key.padEnd(48)} ${ratio.toFixed(2).padStart(6)}  (${where})`);
}

console.log('\n13 套皮肤主色：');
for (const spec of SCHEMES) {
  const pair = pairs.get(spec.id);
  console.log(
    `  ${spec.localizedName.padEnd(3, '　')} ${spec.id.padEnd(10)} H${String(spec.hue).padStart(4)} ` +
      `primary ${hex(pair.light.primary)}  fill ${hex(pair.light.primaryFixedDim)}  ` +
      `light page ${hex(pair.light.surfaceContainer)}  amoled card ${hex(pair.amoled.surfaceContainerHigh)}`,
  );
}

if (failures.length > 0) {
  console.error('\n对比度自检失败：\n  ' + failures.join('\n  '));
  process.exit(1);
}
console.log('\n对比度自检通过：全部组合满足既定阈值。');

if (process.argv.includes('--check')) {
  if (!existsSync(OUTPUT)) {
    console.error(`缺少生成文件：${OUTPUT}`);
    process.exit(1);
  }
  const current = readFileSync(OUTPUT, 'utf8');
  if (current !== kotlin) {
    console.error('生成文件与脚本输出不一致，请运行 npm run generate 更新。');
    process.exit(1);
  }
  console.log(`一致性检查通过：${OUTPUT}`);
} else {
  mkdirSync(dirname(OUTPUT), { recursive: true });
  writeFileSync(OUTPUT, kotlin, 'utf8');
  console.log(`已写入 ${OUTPUT}（${kotlin.split('\n').length - 1} 行）`);
}
