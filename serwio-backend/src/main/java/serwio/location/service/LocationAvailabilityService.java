package serwio.location.service;

import java.time.LocalTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import serwio.exception.FieldValidationException;
import serwio.exception.ResourceNotFoundException;
import serwio.location.dto.AvailabilityRequest;
import serwio.location.dto.AvailabilityResponse;
import serwio.location.model.Location;
import serwio.location.model.LocationAvailability;
import serwio.location.repository.LocationAvailabilityRepository;
import serwio.location.repository.LocationRepository;
import serwio.security.CurrentUser;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LocationAvailabilityService {
    private final LocationRepository locations;
    private final LocationAvailabilityRepository availability;
    private final CurrentUser currentUser;

    public AvailabilityResponse get(UUID id) {
        var location = locations.findByIdAndAssetOwnerUserId(id, currentUser.id())
                .orElseThrow(() -> notFound(id));
        return getForAuthorizedLocation(location);
    }

    public AvailabilityResponse getForAuthorizedLocation(Location location) {
        var rows = availability.findAllByLocationIdOrderByDayOfWeekAscAvailableFromAsc(location.getId());
        return response(location, rows);
    }

    @Transactional
    public AvailabilityResponse replace(UUID id, AvailabilityRequest request) {
        var location = locations.findForUpdateByIdAndAssetOwnerUserId(id, currentUser.id())
                .orElseThrow(() -> notFound(id));
        List<RequestedInterval> intervals = new ArrayList<>();
        Set<Integer> days = new HashSet<>();
        for (int dayIndex = 0; dayIndex < request.days().size(); dayIndex++) {
            var day = request.days().get(dayIndex);
            var dayPath = "days[" + dayIndex + "]";
            if (!days.add(day.dayOfWeek())) {
                throw new FieldValidationException(Map.of(dayPath + ".dayOfWeek", List.of("Dzień tygodnia nie może się powtarzać.")));
            }
            for (int intervalIndex = 0; intervalIndex < day.intervals().size(); intervalIndex++) {
                var interval = day.intervals().get(intervalIndex);
                var path = dayPath + ".intervals[" + intervalIndex + "]";
                var from = LocalTime.parse(interval.from());
                var to = "24:00".equals(interval.to()) ? LocalTime.MIDNIGHT : LocalTime.parse(interval.to());
                if (from.equals(to) && !"24:00".equals(interval.to())) {
                    throw new FieldValidationException(Map.of(path + ".to", List.of("Początek i koniec przedziału nie mogą być równe.")));
                }
                if ("24:00".equals(interval.to()) || !to.isAfter(from)) {
                    intervals.add(new RequestedInterval(row(location, day.dayOfWeek(), from, LocalTime.MIDNIGHT, true), path));
                    if (!to.equals(LocalTime.MIDNIGHT)) {
                        intervals.add(new RequestedInterval(row(location, day.dayOfWeek() % 7 + 1, LocalTime.MIDNIGHT, to, false), path));
                    }
                } else {
                    intervals.add(new RequestedInterval(row(location, day.dayOfWeek(), from, to, false), path));
                }
            }
        }
        intervals.sort(Comparator.comparing((RequestedInterval interval) -> interval.row().getDayOfWeek())
                .thenComparing(interval -> interval.row().getAvailableFrom()));
        RequestedInterval previous = null;
        for (var interval : intervals) {
            var row = interval.row();
            if (previous != null && previous.row().getDayOfWeek().equals(row.getDayOfWeek())
                    && (previous.row().isEndsAtMidnight() || previous.row().getAvailableTo().isAfter(row.getAvailableFrom()))) {
                var message = List.of("Przedziały dostępności nie mogą się nakładać.");
                throw new FieldValidationException(Map.of(previous.path() + ".from", message, interval.path() + ".from", message));
            }
            previous = interval;
        }
        var rows = intervals.stream().map(RequestedInterval::row).toList();
        availability.deleteAll(availability.findAllByLocationIdOrderByDayOfWeekAscAvailableFromAsc(id));
        availability.flush();
        availability.saveAll(rows);
        return response(location, rows);
    }

    private LocationAvailability row(Location location, int day, LocalTime from, LocalTime to, boolean midnight) {
        var row = new LocationAvailability();
        row.setLocation(location);
        row.setDayOfWeek((short) day);
        row.setAvailableFrom(from);
        row.setAvailableTo(to);
        row.setEndsAtMidnight(midnight);
        return row;
    }

    private AvailabilityResponse response(Location location, List<LocationAvailability> rows) {
        Map<Integer, List<AvailabilityRequest.Interval>> days = new TreeMap<>();
        Set<LocationAvailability> consumed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var row : rows) {
            if (!row.isEndsAtMidnight() || row.getAvailableFrom().equals(LocalTime.MIDNIGHT)) continue;
            var next = rows.stream().filter(candidate -> candidate.getDayOfWeek() == row.getDayOfWeek() % 7 + 1
                    && candidate.getAvailableFrom().equals(LocalTime.MIDNIGHT) && !candidate.isEndsAtMidnight()
                    && candidate.getAvailableTo().isBefore(row.getAvailableFrom()))
                    .findFirst();
            if (next.isPresent()) {
                consumed.add(row);
                consumed.add(next.get());
                add(days, row, next.get().getAvailableTo().toString());
            }
        }
        for (var row : rows) {
            if (!consumed.contains(row)) add(days, row, row.isEndsAtMidnight() ? "24:00" : row.getAvailableTo().toString());
        }
        var result = days.entrySet().stream().map(entry -> new AvailabilityRequest.Day(entry.getKey(),
                entry.getValue().stream().sorted(Comparator.comparing(AvailabilityRequest.Interval::from)).toList())).toList();
        return new AvailabilityResponse(location.getId(), location.getTimezone(), result);
    }

    private void add(Map<Integer, List<AvailabilityRequest.Interval>> days, LocationAvailability row, String to) {
        days.computeIfAbsent((int) row.getDayOfWeek(), key -> new ArrayList<>())
                .add(new AvailabilityRequest.Interval(row.getAvailableFrom().toString(), to));
    }

    private record RequestedInterval(LocationAvailability row, String path) {}

    private ResourceNotFoundException notFound(UUID id) {
        return new ResourceNotFoundException("Nie znaleziono lokalizacji: " + id);
    }
}
