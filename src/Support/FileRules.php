<?php

namespace Rishadblack\SyllooAppNative\Support;

/**
 * Which files Share.Send may hand to another app (the PHP twin of Kotlin `ShareRules`, both tested): only a file below
 * one of the app's own folders or below the phone's shared Documents folder, never with a `..` part. Kotlin checks
 * again on the phone, also the real path behind a link.
 */
final class FileRules
{
    public const DOCUMENTS = '/storage/emulated/0/Documents';

    /**
     * The path with `.` and empty parts dropped and `\` read as `/`, or null when it is not absolute, has a `..` part or
     * a NUL character.
     */
    public static function normal(?string $path): ?string
    {
        if ($path === null || $path === '' || str_contains($path, "\0")) {
            return null;
        }

        $path = str_replace('\\', '/', $path);
        $drive = preg_match('/^[A-Za-z]:\//', $path) === 1 ? substr($path, 0, 2) : '';

        if ($drive === '' && ! str_starts_with($path, '/')) {
            return null;
        }

        $parts = array_values(array_filter(explode('/', substr($path, strlen($drive))), fn (string $part) => $part !== '' && $part !== '.'));

        if ($parts === [] || in_array('..', $parts, true)) {
            return null;
        }

        return $drive.'/'.implode('/', $parts);
    }

    /**
     * Whether the path is a file below one of the roots or below the shared Documents folder (never a root itself).
     *
     * @param  list<string|null>  $roots
     */
    public static function allowed(?string $path, array $roots): bool
    {
        $file = self::normal($path);

        if ($file === null) {
            return false;
        }

        foreach ([...$roots, self::DOCUMENTS] as $root) {
            $root = self::normal($root);

            if ($root !== null && str_starts_with($file, $root.'/')) {
                return true;
            }
        }

        return false;
    }
}
