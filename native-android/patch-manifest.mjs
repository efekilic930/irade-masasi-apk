import fs from 'node:fs';

const manifestPath = process.argv[2] || 'android/app/src/main/AndroidManifest.xml';
if (!fs.existsSync(manifestPath)) {
  console.error(`AndroidManifest.xml not found at: ${manifestPath}`);
  process.exit(1);
}

let xml = fs.readFileSync(manifestPath, 'utf8');

// 1. Ensure xmlns:tools is declared on <manifest>
if (!/xmlns:tools=/.test(xml)) {
  xml = xml.replace(
    /<manifest\b([^>]*)>/,
    '<manifest$1 xmlns:tools="http://schemas.android.com/tools">'
  );
}

// 2. Ensure PACKAGE_USAGE_STATS permission is present
const usagePermTag =
  '    <uses-permission android:name="android.permission.PACKAGE_USAGE_STATS" tools:ignore="ProtectedPermissions" />';
if (!xml.includes('android.permission.PACKAGE_USAGE_STATS')) {
  xml = xml.replace(/<application\b/, `${usagePermTag}\n\n    <application`);
}

// 3. Ensure narrow <queries> block for the 6 tracked packages
const trackedPackages = [
  'com.instagram.android',
  'com.zhiliaoapp.musically',
  'com.google.android.youtube',
  'com.whatsapp',
  'com.twitter.android',
  'com.reddit.frontpage',
];

const missingPackages = trackedPackages.filter(
  (pkg) => !xml.includes(`android:name="${pkg}"`)
);

if (missingPackages.length > 0) {
  const pkgLines = missingPackages
    .map((pkg) => `        <package android:name="${pkg}" />`)
    .join('\n');

  if (/<queries>[\s\S]*?<\/queries>/.test(xml)) {
    xml = xml.replace(/<\/queries>/, `${pkgLines}\n    </queries>`);
  } else {
    const queriesBlock = `    <queries>\n${pkgLines}\n    </queries>`;
    xml = xml.replace(/<application\b/, `${queriesBlock}\n\n    <application`);
  }
}

fs.writeFileSync(manifestPath, xml, 'utf8');
console.log(`Patched ${manifestPath} with PACKAGE_USAGE_STATS and <queries> for 6 packages.`);
