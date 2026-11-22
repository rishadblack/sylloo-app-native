<?php

use Illuminate\Filesystem\Filesystem;
use Illuminate\Support\Facades\Artisan;
use Native\Mobile\UI\Theme;
use Rishadblack\SyllooAppNative\Support\BanglaFont;

/*
 * The bundled Bangla font (owner 2026-11-20): Noto Sans Bengali Regular and Bold go into the APK's assets/fonts/ only
 * when the app turns it on, and the app's default font follows the language (the font has no Latin letters).
 */

beforeEach(function () {
    BanglaFont::forget();
    $this->build = sys_get_temp_dir().'/sylloo-native-font-'.bin2hex(random_bytes(4));
    mkdir($this->build.'/app/src/main', 0755, true);
    // The hook needs NativePHP's generated manifest (audit S7: no manifest fails the build).
    copy(dirname(__DIR__).'/Fixtures/AndroidManifest.xml', $this->build.'/app/src/main/AndroidManifest.xml');
    config()->set('sylloo-app-native.push.google_services', '');

    $this->runHook = fn () => expect(Artisan::call('nativephp:sylloo-app-native:copy-assets', [
        '--platform' => 'android',
        '--build-path' => $this->build,
        '--plugin-path' => dirname(__DIR__, 2),
        '--app-id' => 'app.sylloo.app',
    ]))->toBe(0);
});

afterEach(function () {
    BanglaFont::forget();
    (new Filesystem)->deleteDirectory($this->build);
});

it('ships the two font files with their open licence', function () {
    foreach (BanglaFont::FILES as $file) {
        expect(filesize(BanglaFont::folder().'/'.$file))->toBeGreaterThan(100_000)->toBeLessThan(200_000);
    }

    expect(file_get_contents(BanglaFont::folder().'/OFL-NotoSansBengali.txt'))->toContain('SIL Open Font License');
});

it('bundles the font only when the app turns it on, and takes it out again', function () {
    $fonts = $this->build.'/app/src/main/assets/fonts';

    ($this->runHook)();
    expect(is_file($fonts.'/NotoSansBengali-Regular.ttf'))->toBeFalse();

    config()->set('sylloo-app-native.bangla_font', true);
    ($this->runHook)();
    expect(is_file($fonts.'/NotoSansBengali-Regular.ttf'))->toBeTrue()
        ->and(is_file($fonts.'/NotoSansBengali-Bold.ttf'))->toBeTrue()
        ->and(md5_file($fonts.'/NotoSansBengali-Bold.ttf'))->toBe(md5_file(BanglaFont::folder().'/NotoSansBengali-Bold.ttf'));

    config()->set('sylloo-app-native.bangla_font', false);
    ($this->runHook)();
    expect(is_file($fonts.'/NotoSansBengali-Regular.ttf'))->toBeFalse();
});

it('draws Bangla in the bundled font and English in the app\'s own font', function () {
    config()->set('native-ui.fonts', ['default' => 'System']);

    expect(BanglaFont::follow('bn'))->toBe('System');

    config()->set('sylloo-app-native.bangla_font', true);

    expect(BanglaFont::follow('bn'))->toBe(BanglaFont::TOKEN)
        ->and(Theme::all()['fonts']['default'] ?? null)->toBe(BanglaFont::TOKEN)
        ->and(BanglaFont::follow('en'))->toBe('System')
        ->and(Theme::all()['fonts']['default'] ?? null)->toBe('System');
});
