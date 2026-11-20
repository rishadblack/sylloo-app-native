<?php

namespace Rishadblack\SyllooAppNative\Support;

use Native\Mobile\UI\Theme;
use Throwable;

/**
 * The bundled Bangla font (owner 2026-11-20): Noto Sans Bengali (SIL Open Font License), Regular and Bold, in
 * `resources/fonts/`. The copy_assets hook puts the files into the APK when `sylloo-app-native.bangla_font` is on.
 *
 * The font has Bangla letters and digits only (no Latin, not even the space), so it is the app's default font only
 * while the language is Bangla; in English the app keeps the system font. The app calls {@see follow()} when the
 * language is set (e.g. on Laravel's LocaleUpdated); the native-ui theme then draws every text in it, and the bold
 * classes take the Bold file.
 */
final class BanglaFont
{
    /** The font token (the Regular file's name; its Bold sibling follows the font-bold class). */
    public const TOKEN = 'NotoSansBengali-Regular';

    /** The font files bundled with this package. */
    public const FILES = ['NotoSansBengali-Regular.ttf', 'NotoSansBengali-Bold.ttf'];

    /** The default font last sent to the theme, so the same language does not push the theme again. */
    private static ?string $sent = null;

    public static function enabled(): bool
    {
        return (bool) config('sylloo-app-native.bangla_font', false);
    }

    /**
     * The folder of the bundled font files.
     */
    public static function folder(): string
    {
        return dirname(__DIR__, 2).'/resources/fonts';
    }

    /**
     * The app's default font for a language: the Bangla font in Bangla (when bundled), else the app's own default.
     */
    public static function defaultFor(string $locale): string
    {
        $own = (string) (config('native-ui.fonts.default') ?: 'System');

        return self::enabled() && str_starts_with(strtolower($locale), 'bn') ? self::TOKEN : $own;
    }

    /**
     * Make the theme's default font follow the language. Answers the default font now in use.
     */
    public static function follow(string $locale): string
    {
        $default = self::defaultFor($locale);

        if ($default === self::$sent || ! class_exists(Theme::class)) {
            return $default;
        }

        self::$sent = $default;
        $aliases = array_merge((array) config('native-ui.fonts', []), ['default' => $default]);

        try {
            Theme::fonts($aliases, push: true);
        } catch (Throwable) {
            // Off the phone (tests, artisan) there is no native side to push to.
        }

        return $default;
    }

    /**
     * For tests: forget what was sent.
     */
    public static function forget(): void
    {
        self::$sent = null;
    }
}
