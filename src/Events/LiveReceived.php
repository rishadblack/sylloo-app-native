<?php

namespace Rishadblack\SyllooAppNative\Events;

use Illuminate\Foundation\Events\Dispatchable;
use Native\Mobile\Events\Contracts\DispatchableFromNative;

/**
 * One event of a joined channel (Live.Subscribe): its name (e.g. `.update_event` as the office broadcasts it), the
 * channel and the data as JSON text. Only data: the app decides what it means.
 */
class LiveReceived implements DispatchableFromNative
{
    use Dispatchable;

    public function __construct(public string $event, public string $channel, public string $data = '{}') {}

    /**
     * The data as an array (an empty one when it is not a JSON object).
     *
     * @return array<string, mixed>
     */
    public function payload(): array
    {
        $decoded = json_decode($this->data, true);

        return is_array($decoded) ? $decoded : [];
    }
}
