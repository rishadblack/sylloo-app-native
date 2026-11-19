<?php

namespace Rishadblack\SyllooAppNative;

use Rishadblack\SyllooAppNative\Support\Bridge;
use Rishadblack\SyllooAppNative\Support\FileRules;

/**
 * Share a file the app wrote through Android's share sheet (bridge function Share.Send): a report, an export, a
 * receipt PDF. Only a file inside the app's storage (`storage_path()`) or the phone's shared Documents folder
 * ({@see FileRules}); the phone copies it into its cache and hands it to the app the person picks with a read grant of
 * that copy only. Off unless the app turns on `sylloo-app-native.features.share`: then it answers `not_set_up` and
 * never asks the phone. Named FileShare so it never meets NativePHP's own `Share` facade.
 */
class FileShare
{
    public const STARTED = 'started';

    public const NOT_SET_UP = 'not_set_up';

    public const NOT_ALLOWED = 'not_allowed';

    public const NOT_FOUND = 'not_found';

    public const TOO_BIG = 'too_big';

    public const FAILED = 'failed';

    public function enabled(): bool
    {
        return (bool) config('sylloo-app-native.features.share', false);
    }

    /**
     * Open the share sheet for the file. Answers at once: `started` (the sheet is open), `not_set_up`, `not_allowed`
     * (outside the allowed folders), `not_found`, `too_big` (over 50 MB) or `failed` (no phone, no screen).
     */
    public function send(string $path, ?string $mimeType = null, ?string $title = null, ?string $id = null): string
    {
        if (! $this->enabled()) {
            return self::NOT_SET_UP;
        }

        if (! FileRules::allowed($path, $this->roots())) {
            return self::NOT_ALLOWED;
        }

        if (! is_file($path)) {
            return self::NOT_FOUND;
        }

        $answer = Bridge::call('Share.Send', array_filter([
            'path' => $path,
            'mime_type' => $mimeType,
            'title' => $title,
            'id' => $id,
        ], fn ($value) => $value !== null));

        $status = $answer['status'] ?? null;

        return in_array($status, [self::STARTED, self::NOT_SET_UP, self::NOT_ALLOWED, self::NOT_FOUND, self::TOO_BIG], true) ? $status : self::FAILED;
    }

    /**
     * The app's own folders PHP knows: its storage (also by its real path, the phone keeps it behind a link).
     *
     * @return list<string>
     */
    public function roots(): array
    {
        $storage = storage_path();

        return array_values(array_unique(array_filter([$storage, realpath($storage) ?: null])));
    }
}
