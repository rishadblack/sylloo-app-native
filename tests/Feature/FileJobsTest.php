<?php

use Illuminate\Filesystem\Filesystem;
use Native\Mobile\Testing\Native;
use Rishadblack\SyllooAppNative\Documents;
use Rishadblack\SyllooAppNative\Events\DocumentPicked;
use Rishadblack\SyllooAppNative\FileShare;
use Rishadblack\SyllooAppNative\Support\FeatureManifest;
use Rishadblack\SyllooAppNative\Support\FileRules;

/*
 * Share.Send (features.share) and Documents.Open (features.documents): a file of the app through Android's share
 * sheet, and a file the person picks copied into the app. Both off unless switched on; neither adds anything to the
 * build but its boolean.
 */

beforeEach(function () {
    $this->bridge = Native::fakeBridge();
    $this->file = storage_path('app/sylloo-share-test/z-report.pdf');
    (new Filesystem)->ensureDirectoryExists(dirname($this->file));
    file_put_contents($this->file, '%PDF-1.4');
});

afterEach(function () {
    (new Filesystem)->deleteDirectory(dirname($this->file));
});

it('answers not_set_up without asking the phone while switched off', function () {
    expect(app(FileShare::class)->enabled())->toBeFalse()
        ->and(app(FileShare::class)->send($this->file))->toBe('not_set_up')
        ->and(app(Documents::class)->enabled())->toBeFalse()
        ->and(app(Documents::class)->open(['application/json'], 'import'))->toBe('not_set_up');

    $this->bridge->assertNothingCalled();
});

it('adds nothing to the build but the switches', function () {
    $manifest = '<manifest><application></application></manifest>';

    expect(FeatureManifest::apply($manifest, ['share' => true, 'documents' => true]))->toBe($manifest)
        ->and(FeatureManifest::values(['share' => true]))->toContain('<bool name="sylloo_feature_share">true</bool>')
        ->toContain('<bool name="sylloo_feature_documents">false</bool>');
});

describe('Share switched on', function () {
    beforeEach(function () {
        config()->set('sylloo-app-native.features.share', true);
    });

    it('opens the share sheet for a file of the app storage', function () {
        $this->bridge->respondTo('Share.Send', ['status' => 'started']);

        expect(app(FileShare::class)->send($this->file, 'application/pdf', 'Send the Z report', 'z-7'))->toBe('started');

        $this->bridge->assertCalled('Share.Send', fn ($p) => $p === ['path' => $this->file, 'mime_type' => 'application/pdf', 'title' => 'Send the Z report', 'id' => 'z-7']);
    });

    it('sends only the path when nothing else is given', function () {
        $this->bridge->respondTo('Share.Send', ['status' => 'started']);

        app(FileShare::class)->send($this->file);

        $this->bridge->assertCalled('Share.Send', fn ($p) => $p === ['path' => $this->file]);
    });

    it('refuses a path outside the allowed folders without asking the phone', function () {
        $share = app(FileShare::class);

        expect($share->send('/data/user/0/other.app/files/secret.db'))->toBe('not_allowed')
            ->and($share->send(storage_path('app/../../.env')))->toBe('not_allowed')
            ->and($share->send('relative/z-report.pdf'))->toBe('not_allowed');

        $this->bridge->assertNothingCalled();
    });

    it('answers not_found for a missing file without asking the phone', function () {
        expect(app(FileShare::class)->send(storage_path('app/nope.pdf')))->toBe('not_found');

        $this->bridge->assertNothingCalled();
    });

    it('passes on the phone refusals and reads anything else as failed', function () {
        $this->bridge->respondTo('Share.Send', ['status' => 'too_big']);
        expect(app(FileShare::class)->send($this->file))->toBe('too_big');

        $this->bridge->respondTo('Share.Send', ['status' => 'weird']);
        expect(app(FileShare::class)->send($this->file))->toBe('failed');
    });
});

it('allows only files below the app folders or the shared Documents folder, like Kotlin ShareRules', function () {
    $roots = ['/data/user/0/pos.sylloo.app', null];

    expect(FileRules::allowed('/data/user/0/pos.sylloo.app/app_storage/persisted_data/storage/app/z.pdf', $roots))->toBeTrue()
        ->and(FileRules::allowed('/storage/emulated/0/Documents/Sylloo/stock.json', $roots))->toBeTrue()
        ->and(FileRules::allowed('/storage/emulated/0/Documents/./stock.json', []))->toBeTrue()
        ->and(FileRules::allowed('C:\\app\\storage\\app\\z.pdf', ['C:\\app\\storage']))->toBeTrue()
        ->and(FileRules::allowed('/data/user/0/pos.sylloo.app/../other.app/a.db', $roots))->toBeFalse()
        ->and(FileRules::allowed('/storage/emulated/0/Documents/../DCIM/a.jpg', $roots))->toBeFalse()
        ->and(FileRules::allowed('/data/user/0/pos.sylloo.app.evil/a.pdf', $roots))->toBeFalse()
        ->and(FileRules::allowed('/storage/emulated/0/Download/a.pdf', $roots))->toBeFalse()
        ->and(FileRules::allowed('/storage/emulated/0/Documents', $roots))->toBeFalse()
        ->and(FileRules::allowed('/data/user/0/pos.sylloo.app', $roots))->toBeFalse()
        ->and(FileRules::allowed("/storage/emulated/0/Documents/a\0.pdf", $roots))->toBeFalse()
        ->and(FileRules::allowed('relative/a.pdf', $roots))->toBeFalse()
        ->and(FileRules::allowed('', $roots))->toBeFalse()
        ->and(FileRules::normal('//a/./b//c.txt'))->toBe('/a/b/c.txt')
        ->and(FileRules::normal('/'))->toBeNull();
});

describe('Documents switched on', function () {
    beforeEach(function () {
        config()->set('sylloo-app-native.features.documents', true);
    });

    it('opens the chooser with the types and the id', function () {
        $this->bridge->respondTo('Documents.Open', ['status' => 'asking']);

        expect(app(Documents::class)->open([' Application/JSON ', 'text/csv', 'nope', 'text/csv'], 'import'))->toBe('asking');

        $this->bridge->assertCalled('Documents.Open', fn ($p) => $p === ['mime_types' => ['application/json', 'text/csv'], 'id' => 'import']);
    });

    it('asks for any file by default and when no type looks like one', function () {
        $this->bridge->respondTo('Documents.Open', ['status' => 'asking']);

        app(Documents::class)->open();
        app(Documents::class)->open(['../../x']);

        $this->bridge->assertCalledTimes('Documents.Open', 2);
        $this->bridge->assertCalled('Documents.Open', fn ($p) => $p === ['mime_types' => ['*/*']]);
    });

    it('answers failed off the phone', function () {
        expect(app(Documents::class)->open())->toBe('failed');
    });

    it('removes only a copy in its own folder', function () {
        $copy = storage_path('app/sylloo-share-test/'.Documents::FOLDER.'/1700000000000-stock.json');
        (new Filesystem)->ensureDirectoryExists(dirname($copy));
        file_put_contents($copy, '{}');

        $deeper = storage_path('app/sylloo-share-test/'.Documents::FOLDER.'/x/secret.json');
        (new Filesystem)->ensureDirectoryExists(dirname($deeper));
        file_put_contents($deeper, '{}');

        expect(app(Documents::class)->forget($this->file))->toBeFalse()
            ->and(file_exists($this->file))->toBeTrue()
            ->and(app(Documents::class)->forget($deeper))->toBeFalse()
            ->and(app(Documents::class)->forget(dirname($copy).'/x/../x/secret.json'))->toBeFalse()
            ->and(file_exists($deeper))->toBeTrue()
            ->and(app(Documents::class)->forget($copy))->toBeTrue()
            ->and(file_exists($copy))->toBeFalse();
    });
});

it('reads the chooser answer', function () {
    $picked = new DocumentPicked('picked', 'import', '/data/user/0/pos.sylloo.app/files/sylloo_documents/1-stock.json', 'stock.json', 120);
    $tooBig = new DocumentPicked('failed', 'import', reason: 'too_big');

    expect($picked->picked())->toBeTrue()
        ->and($picked->size)->toBe(120)
        ->and($tooBig->picked())->toBeFalse()
        ->and($tooBig->reason)->toBe('too_big')
        ->and((new DocumentPicked)->status)->toBe('cancelled');
});
