<?php

namespace Rishadblack\SyllooAppNative;

use Rishadblack\SyllooAppNative\Support\Bridge;

/**
 * A page on the device's second screen (bridge functions Display.Screens / Display.Show / Display.Hide): a POS
 * terminal's customer-facing display, a tablet on an HDMI or wireless screen. Android's Presentation API draws a web
 * view on the first presentation display; the page is the app's own self-contained HTML (no network, no script), sent
 * again whenever it changes. A device without a second screen answers `no_screen`. Off unless the app turns on
 * `sylloo-app-native.features.display`: then it answers `not_set_up` and never asks the phone. Needs no permission.
 */
class SecondScreen
{
    public const SHOWN = 'shown';

    public const HIDDEN = 'hidden';

    public const NO_SCREEN = 'no_screen';

    public const NOT_SET_UP = 'not_set_up';

    public const TOO_BIG = 'too_big';

    public const FAILED = 'failed';

    /** The largest page the phone takes (pictures inline as data addresses count). */
    public const MAX_BYTES = 2 * 1024 * 1024;

    public function enabled(): bool
    {
        return (bool) config('sylloo-app-native.features.display', false);
    }

    /**
     * The second screens the device has now (id, name, width and height in pixels); none while switched off.
     *
     * @return list<array{id: int, name: string, width: int, height: int}>
     */
    public function screens(): array
    {
        if (! $this->enabled()) {
            return [];
        }

        $answer = Bridge::call('Display.Screens');

        return collect((array) ($answer['screens'] ?? []))
            ->filter(fn ($screen) => is_array($screen) && isset($screen['id']))
            ->map(fn (array $screen) => [
                'id' => (int) $screen['id'],
                'name' => (string) ($screen['name'] ?? ''),
                'width' => (int) ($screen['width'] ?? 0),
                'height' => (int) ($screen['height'] ?? 0),
            ])
            ->values()
            ->all();
    }

    /**
     * Show the page on the second screen (or put it in place of the one showing). Answers `shown`, `no_screen`,
     * `not_set_up`, `too_big` (over {@see self::MAX_BYTES}) or `failed`.
     */
    public function show(string $html): string
    {
        if (! $this->enabled()) {
            return self::NOT_SET_UP;
        }

        if (trim($html) === '') {
            return self::FAILED;
        }

        if (strlen($html) > self::MAX_BYTES) {
            return self::TOO_BIG;
        }

        $status = Bridge::call('Display.Show', ['html' => $html])['status'] ?? null;

        return in_array($status, [self::SHOWN, self::NO_SCREEN, self::NOT_SET_UP, self::TOO_BIG], true) ? $status : self::FAILED;
    }

    /**
     * Take the page off the second screen (it goes back to mirroring, or black). Answers `hidden` or `not_set_up`.
     */
    public function hide(): string
    {
        if (! $this->enabled()) {
            return self::NOT_SET_UP;
        }

        Bridge::call('Display.Hide');

        return self::HIDDEN;
    }
}
