<?php

use Native\Mobile\Events\Concerns\BroadcastsGlobally;
use Rishadblack\SyllooAppBase\Screens\Screen;
use Rishadblack\SyllooAppNative\Events\PushPermissionAnswered;
use Rishadblack\SyllooAppNative\Events\PushTokenAnswered;
use Rishadblack\SyllooAppNative\Events\UpdateAnswered;
use Rishadblack\SyllooAppNative\Events\UpdateProgress;
use Rishadblack\SyllooAppNative\Faces\NativeLook;

/**
 * Manifest and file checks for sylloo-app-native. Run with: ./vendor/bin/pest
 */
beforeEach(function () {
    $this->pluginPath = dirname(__DIR__);
    $this->manifest = json_decode(file_get_contents($this->pluginPath.'/nativephp.json'), true);
    $this->kotlin = implode("\n", array_map('file_get_contents', glob($this->pluginPath.'/resources/android/*.kt')));
});

it('has a valid manifest with the jobs of plan §4.6', function () {
    expect($this->manifest)->toBeArray()
        ->and($this->manifest['namespace'])->toBe('SyllooAppNative')
        ->and(array_column($this->manifest['bridge_functions'], 'name'))->toBe([
            'Clock.Elapsed', 'Secret.Set', 'Secret.Get', 'Secret.Delete', 'Lock.Status', 'Lock.Prompt', 'Location.Fix',
            'Camera.Take', 'Qr.Scan', 'Push.Permission', 'Push.Token', 'Push.Opened', 'Push.Labels', 'Sync.Schedule', 'Sync.Cancel',
            'Update.Install', 'Window.Clear', 'Print.Receipt', 'Print.Printers', 'Print.Drawer', 'Scan.Keys',
            'Scan.Camera', 'Scan.Answer', 'Sms.Send', 'Sms.Sims', 'Sms.Permission', 'Messages.Start', 'Messages.Work',
            'Messages.Stop', 'Messages.Status', 'Notice.Schedule', 'Notice.Cancel', 'Notice.Opened', 'Calls.Recent',
            'Calls.Ended', 'Calls.Permission', 'Calls.Status', 'Calls.Folder', 'Calls.FolderStatus', 'Calls.Recording', 'Calls.RecordingDrop',
            'Live.Start', 'Live.Subscribe', 'Live.Stop', 'Live.Status', 'Share.Send', 'Documents.Open', 'Display.Screens', 'Display.Show', 'Display.Hide',
        ]);
});

it('keeps the till jobs Bluetooth and USB lines out of the manifest (the build hook adds them only when switched on)', function () {
    $android = json_encode($this->manifest['android']);

    expect($android)->not->toContain('BLUETOOTH')
        ->not->toContain('usb');
});

it('gives every job the context only, so the background run can use them with no screen', function () {
    foreach ($this->manifest['bridge_functions'] as $function) {
        expect($function['android_params'] ?? null)->toBe(['context'], $function['name']);
    }
});

it('declares the permissions and only free, open dependencies', function () {
    // Location, fingerprint and APK install are switched jobs now (audit S6), never in every app's manifest.
    expect($this->manifest['android']['permissions'])->toEqualCanonicalizing([
        'android.permission.CAMERA', 'android.permission.POST_NOTIFICATIONS',
    ])->and($this->manifest['android']['dependencies']['implementation'])->toBe([
        'androidx.biometric:biometric:1.1.0',
        'com.google.guava:guava:33.3.1-android',
        'com.google.zxing:core:3.5.3',
        'androidx.work:work-runtime-ktx:2.10.0',
        'com.google.firebase:firebase-messaging:24.1.0',
        'androidx.camera:camera-core:1.4.1',
        'androidx.camera:camera-camera2:1.4.1',
        'androidx.camera:camera-lifecycle:1.4.1',
        'androidx.camera:camera-view:1.4.1',
        'com.squareup.okhttp3:okhttp:4.12.0',
    ])->and($this->manifest['android']['permissions'])->not->toContain('android.permission.ACCESS_BACKGROUND_LOCATION');
});

it('has a Kotlin class for every Android bridge function', function () {
    foreach ($this->manifest['bridge_functions'] as $function) {
        $parts = explode('.', $function['android']);
        $class = array_pop($parts);
        $object = array_pop($parts);

        expect($this->kotlin)->toContain('package '.implode('.', $parts))
            ->toContain("object {$object}")
            // Inside that object's own braces (audit: a class of the same name in a later object passed too).
            ->and(kotlinObjectBody($this->kotlin, $object))->toMatch('/\bclass '.$class.'\(/', $function['name']);
    }
});

/** The text between the braces of `object $name { … }` in the Kotlin sources (braces counted). */
function kotlinObjectBody(string $kotlin, string $name): string
{
    if (preg_match('/\bobject '.preg_quote($name, '/').'\s*\{/', $kotlin, $match, PREG_OFFSET_CAPTURE) !== 1) {
        return '';
    }

    $start = $match[0][1] + strlen($match[0][0]);
    $depth = 1;

    for ($at = $start; $at < strlen($kotlin); $at++) {
        $depth += match ($kotlin[$at]) {
            '{' => 1,
            '}' => -1,
            default => 0,
        };

        if ($depth === 0) {
            return substr($kotlin, $start, $at - $start);
        }
    }

    return '';
}

it('has the activities and the messaging service in its Kotlin, none of them open to other apps', function () {
    foreach ([...$this->manifest['android']['activities'], ...$this->manifest['android']['services']] as $component) {
        expect($this->kotlin)->toContain('class '.ltrim($component['name'], '.').' ')
            ->and($component['exported'])->toBeFalse();
    }
});

it('adds the cloud window element with its renderer and events', function () {
    $window = $this->manifest['components'][0];

    expect($window['type'])->toBe('sylloo_window')
        ->and(class_exists($window['element']))->toBeTrue()
        ->and(class_exists($window['blade']))->toBeTrue()
        ->and($window['element_events'])->toBe(['leave', 'ended', 'navigated', 'failed'])
        ->and($this->kotlin)->toContain('object '.substr(strrchr($window['android_renderer'], '.'), 1));
});

it('lists every event class it sends from Kotlin', function () {
    preg_match_all('/SyllooEvents\.send\("(\w+)"/', $this->kotlin, $sent);

    foreach (array_unique($sent[1]) as $event) {
        expect($this->manifest['events'])->toContain('Rishadblack\\SyllooAppNative\\Events\\'.$event);
    }

    foreach ($this->manifest['events'] as $event) {
        expect(class_exists($event))->toBeTrue($event);
    }
});

it('keeps the JVM tests out of the app code', function () {
    expect(glob($this->pluginPath.'/resources/android/*Test.kt'))->toBe([])
        ->and(glob($this->pluginPath.'/resources/android-tests/*Test.kt'))->not->toBe([]);
});

it('is a nativephp-plugin composer package', function () {
    $composer = json_decode(file_get_contents($this->pluginPath.'/composer.json'), true);

    expect($composer['type'])->toBe('nativephp-plugin')
        ->and($composer['extra']['nativephp']['manifest'])->toBe('nativephp.json');
});

it('lets the app\'s own listeners hear the answers it listens for wherever the person is', function () {
    // NativePHP 4.8 EDGE hands a device event only to the live screen's #[On] handlers unless it is marked; the apps
    // listen for these with Event::listen (the update answer, the push permission and token).
    foreach ([
        UpdateAnswered::class,
        UpdateProgress::class,
        PushPermissionAnswered::class,
        PushTokenAnswered::class,
    ] as $event) {
        expect(is_subclass_of($event, BroadcastsGlobally::class))->toBeTrue($event);
    }
});

it('names its Kotlin bridge objects apart from NativePHP\'s own plugins, so an app can install both', function () {
    // The generated PluginBridgeFunctionRegistration.kt imports every bridge object by its short name: mobile-share's
    // com.nativephp.share.ShareFunctions made "ShareFunctions" ambiguous (Sylloo App build, 2026-11-20).
    $taken = ['ShareFunctions', 'BrowserFunctions', 'CameraFunctions', 'GalleryFunctions', 'NetworkFunctions', 'NativeUIThemeFunctions', 'NativeUITransitionFunctions'];

    $objects = collect($this->manifest['bridge_functions'])
        ->map(fn (array $function) => explode('.', $function['android'])[count(explode('.', $function['android'])) - 2])
        ->unique()->values();

    foreach ($objects as $object) {
        expect($taken)->not->toContain($object)
            ->and($this->kotlin)->toContain('object '.$object.' {');
    }

    expect($objects)->toContain('FileShareFunctions');
});

it('draws the primary colour word in the app\'s own theme colour, light and dark', function () {
    expect(NativeLook::text('primary'))->toBe('text-theme-primary')
        ->and(NativeLook::soft('primary'))->toBe('bg-theme-primary/15')
        ->and(NativeLook::text('success'))->toBe('text-green-600');
});

it('tries an answer again while no native screen takes events yet, so Laravel hears it', function () {
    // Push.Permission answered at once (already granted) while Sylloo App's Home was starting: the queue dropped it.
    expect($this->kotlin)->toContain('NativeElementBridge.postNativeEventToQueue(name, json)')
        ->and($this->kotlin)->toContain('QUEUE_TRIES')
        ->and($this->kotlin)->not->toContain('NativeElementBridge.sendNativeEvent(name, payload.toString())');
});

it('draws every icon the base names with a Material icon of its own (audit: seven had none)', function () {
    $base = dirname((string) (new ReflectionClass(Screen::class))->getFileName(), 2);
    $named = [];

    foreach (new RecursiveIteratorIterator(new RecursiveDirectoryIterator(dirname($base).'/src')) as $file) {
        if ($file->isFile() && str_ends_with($file->getFilename(), '.php')) {
            preg_match_all("/(?:bi bi-|icon: *'|'icon' *=> *')([a-z0-9-]+)/", (string) file_get_contents($file->getPathname()), $found);
            $named = [...$named, ...$found[1]];
        }
    }

    $missing = array_values(array_diff(array_unique($named), ['bi'], array_keys(NativeLook::ICONS)));

    expect($named)->not->toBe([])->and($missing)->toBe([]);
});
