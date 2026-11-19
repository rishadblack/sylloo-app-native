<?php

namespace Rishadblack\SyllooAppNative\Events;

use Illuminate\Foundation\Events\Dispatchable;
use Native\Mobile\Events\Contracts\DispatchableFromNative;

/**
 * Android's file chooser answered Documents.Open: `picked` (the app's own copy at `path`, the file's `name` as the
 * phone showed it, `size` in bytes), `cancelled`, or `failed` (`reason` `too_big` over 5 MB, or `unreadable`).
 */
class DocumentPicked implements DispatchableFromNative
{
    use Dispatchable;

    public function __construct(
        public string $status = 'cancelled',
        public ?string $id = null,
        public ?string $path = null,
        public ?string $name = null,
        public ?int $size = null,
        public ?string $reason = null,
    ) {}

    public function picked(): bool
    {
        return $this->status === 'picked' && $this->path !== null;
    }
}
