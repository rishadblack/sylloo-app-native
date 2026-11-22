<?php

namespace Rishadblack\SyllooAppNative;

use Rishadblack\SyllooAppNative\Events\DocumentPicked;
use Rishadblack\SyllooAppNative\Support\Bridge;

/**
 * Let the person pick a file with Android's file chooser (bridge function Documents.Open, the Storage Access
 * Framework): e.g. a stock list or a backup to import. The phone copies the picked file's bytes into the app's own
 * folder (`files/sylloo_documents/`, at most {@see MAX_BYTES}) and answers with {@see DocumentPicked}. No storage
 * permission: the chooser gives a read grant of that one file. Off unless the app turns on
 * `sylloo-app-native.features.documents`: then it answers `not_set_up` and never asks the phone.
 */
class Documents
{
    public const MAX_BYTES = 5 * 1024 * 1024;

    public const NOT_SET_UP = 'not_set_up';

    public const FOLDER = 'sylloo_documents';

    public function enabled(): bool
    {
        return (bool) config('sylloo-app-native.features.documents', false);
    }

    /**
     * Open the chooser, filtered on the types (e.g. `['application/json']`). Answers `asking` (the answer comes as
     * {@see DocumentPicked} with this id), `not_set_up` or `failed` (no phone, no screen).
     *
     * @param  list<string>  $mimeTypes
     */
    public function open(array $mimeTypes = ['*/*'], ?string $id = null): string
    {
        if (! $this->enabled()) {
            return self::NOT_SET_UP;
        }

        $types = array_values(array_unique(array_filter($mimeTypes, fn ($type) => is_string($type) && preg_match('#^[a-z0-9*][a-z0-9.+-]*/[a-z0-9*][a-z0-9.+*-]*$#i', trim($type)) === 1)));

        $answer = Bridge::call('Documents.Open', array_filter([
            'mime_types' => $types === [] ? ['*/*'] : array_map(fn (string $type) => strtolower(trim($type)), $types),
            'id' => $id,
        ], fn ($value) => $value !== null));

        $status = $answer['status'] ?? null;

        return in_array($status, ['asking', self::NOT_SET_UP], true) ? $status : 'failed';
    }

    /**
     * Remove the app's copy of a picked file once it is read. Only a file in the copies folder; false otherwise.
     */
    public function forget(string $path): bool
    {
        // Only a file right inside the folder, its real place (audit: any path with the folder's name somewhere passed).
        $real = realpath($path);

        if ($real === false || ! is_file($real) || basename(dirname($real)) !== self::FOLDER) {
            return false;
        }

        return @unlink($real);
    }
}
