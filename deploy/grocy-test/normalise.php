<?php

/*
 * Reads recordings one after the other and replaces what Grocy makes anew in every run, so that two runs can be
 * compared ("grocy.sh compare"): points in time, days reckoned from the day of the run, the random ids of stock entries
 * and bookings, and the kernel of the machine. An id becomes its number in the order of appearance, so that the links
 * between the records are still compared.
 */

declare(strict_types=1);

const DAYS_FROM_TODAY = 400; // seed.php gives no date of its own this near

$text = stream_get_contents(STDIN);
if (preg_match('/"time_local":"(\d{4}-\d\d-\d\d)/', $text, $found) !== 1) {
    fwrite(STDERR, "ERROR: no system-time.json among the recordings, so the day of the run is not known\n");
    exit(1);
}
$today = new DateTimeImmutable($found[1]);

$text = preg_replace('/(?!2999)\d{4}-\d\d-\d\d[ T]\d\d:\d\d:\d\d/', '<time>', $text);
$text = preg_replace('/"timestamp":\d+/', '"timestamp":"<time>"', $text);

$text = preg_replace('/"os":"[^"]*"/', '"os":"<kernel>"', $text);

$text = preg_replace_callback('/"\d{4}-\d\d-\d\d"/', function (array $match) use ($today): string {
    $days = (int) $today->diff(new DateTimeImmutable(trim($match[0], '"')))->format('%r%a');
    return abs($days) > DAYS_FROM_TODAY ? $match[0] : sprintf('"<today%+d>"', $days);
}, $text);

$numbers = [];
$text = preg_replace_callback('/"(stock_id|correlation_id|transaction_id)":"(x?[0-9a-f]{13})"/',
    function (array $match) use (&$numbers): string {
        $numbers[$match[2]] ??= count($numbers) + 1;
        return sprintf('"%s":"<id %d>"', $match[1], $numbers[$match[2]]);
    }, $text);

// One property per line, or a difference would be a line of thousands of characters.
echo str_replace([',"', '},{'], [",\n\"", "},\n{"], $text), "\n";
