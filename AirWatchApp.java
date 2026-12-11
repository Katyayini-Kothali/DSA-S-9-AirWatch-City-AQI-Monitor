import java.util.*;

public class AirWatchApp {

    // Sorted breakpoint thresholds and corresponding AQI sub-indices (k = 7 breakpoints -> 6 intervals)
    static final double[] BREAKPOINTS = {0.0, 30.0, 60.0, 90.0, 120.0, 250.0, 500.0};
    static final int[] SUB_INDICES = {0, 50, 100, 200, 300, 400, 500};

    static final String[] POLLUTANTS = {"PM2.5", "PM10", "NO2", "SO2", "CO", "O3"};

    static class Metrics {
        long operations = 0;
        long elapsedNanos = 0;
    }

    static class StationReading {
        String stationId;
        String timestamp;
        double[] concentrations; // length m = 6 pollutants

        StationReading(String stationId, String timestamp, double[] concentrations) {
            this.stationId = stationId;
            this.timestamp = timestamp;
            this.concentrations = concentrations;
        }
    }

    static class ZoneNode {
        String id;
        String name;
        StationReading reading; // non-null for leaf sensor/station nodes
        List<ZoneNode> children = new ArrayList<>();

        ZoneNode(String id, String name, StationReading reading) {
            this.id = id;
            this.name = name;
            this.reading = reading;
        }

        boolean isLeaf() {
            return reading != null;
        }
    }

    static class TrendEntry {
        String timestamp;
        String zoneId;
        double aqi;

        TrendEntry(String timestamp, String zoneId, double aqi) {
            this.timestamp = timestamp;
            this.zoneId = zoneId;
            this.aqi = aqi;
        }
    }

    // =========================================================================
    // MODULE 1: Complexity & Algorithmic Thinking
    // =========================================================================

    // Brute-force linear scan across (k - 1) intervals -> O(k) per lookup, O(m * k) across m pollutants
    public static double computeSubIndexLinear(double conc, double[] bp, int[] idx, Metrics metrics) {
        if (bp == null || idx == null || bp.length != idx.length || bp.length < 2) {
            return -1.0;
        }
        for (int i = 0; i < bp.length - 1; i++) {
            if (metrics != null) metrics.operations += 2; // conc >= bp[i] && conc <= bp[i + 1]
            if (conc >= bp[i] && conc <= bp[i + 1]) {
                if (metrics != null) metrics.operations += 4; // linear interpolation arithmetic
                return idx[i] + (idx[i + 1] - idx[i]) * (conc - bp[i]) / (bp[i + 1] - bp[i]);
            }
        }
        return -1.0;
    }

    // Binary search on sorted breakpoints -> O(log k) per lookup, O(m * log k) across m pollutants
    public static double computeSubIndexBinary(double conc, double[] bp, int[] idx, Metrics metrics) {
        if (bp == null || idx == null || bp.length != idx.length || bp.length < 2) {
            return -1.0;
        }
        if (conc < bp[0] || conc > bp[bp.length - 1]) {
            return -1.0;
        }
        int lo = 0;
        int hi = bp.length - 2;
        while (lo <= hi) {
            if (metrics != null) metrics.operations++;
            int mid = lo + (hi - lo) / 2;
            if (metrics != null) metrics.operations += 2;
            if (conc >= bp[mid] && conc <= bp[mid + 1]) {
                if (metrics != null) metrics.operations += 4;
                return idx[mid] + (idx[mid + 1] - idx[mid]) * (conc - bp[mid]) / (bp[mid + 1] - bp[mid]);
            } else if (conc < bp[mid]) {
                hi = mid - 1;
            } else {
                lo = mid + 1;
            }
        }
        return -1.0;
    }

    // Computes sub-indices for all m pollutants and returns overall AQI (max sub-index)
    public static double[] computeAllSubIndices(double[] concentrations, boolean useBinary, Metrics metrics) {
        double[] subIndices = new double[concentrations.length];
        for (int p = 0; p < concentrations.length; p++) {
            double val = useBinary
                    ? computeSubIndexBinary(concentrations[p], BREAKPOINTS, SUB_INDICES, metrics)
                    : computeSubIndexLinear(concentrations[p], BREAKPOINTS, SUB_INDICES, metrics);
            // Clamp out-of-upper-bound readings to top index if above max breakpoint
            if (val < 0 && concentrations[p] > BREAKPOINTS[BREAKPOINTS.length - 1]) {
                val = SUB_INDICES[SUB_INDICES.length - 1];
            } else if (val < 0) {
                val = 0.0;
            }
            subIndices[p] = val;
        }
        return subIndices;
    }

    public static double overallAqi(double[] subIndices) {
        double max = 0.0;
        for (double s : subIndices) {
            if (s > max) max = s;
        }
        return max;
    }

    public static String classifyAqi(double aqi) {
        if (aqi <= 50) return "Good";
        if (aqi <= 100) return "Satisfactory";
        if (aqi <= 200) return "Moderate";
        if (aqi <= 300) return "Poor";
        if (aqi <= 400) return "Very Poor";
        return "Severe";
    }

    public static void runComplexityBenchmark(int readingsCount) {
        Random rng = new Random(42);
        double[][] dataset = new double[readingsCount][POLLUTANTS.length];
        for (int i = 0; i < readingsCount; i++) {
            for (int p = 0; p < POLLUTANTS.length; p++) {
                dataset[i][p] = rng.nextDouble() * 480.0;
            }
        }

        Metrics linearMetrics = new Metrics();
        long t0 = System.nanoTime();
        double checksumLinear = 0.0;
        for (int i = 0; i < readingsCount; i++) {
            checksumLinear += overallAqi(computeAllSubIndices(dataset[i], false, linearMetrics));
        }
        linearMetrics.elapsedNanos = System.nanoTime() - t0;

        Metrics binaryMetrics = new Metrics();
        long t1 = System.nanoTime();
        double checksumBinary = 0.0;
        for (int i = 0; i < readingsCount; i++) {
            checksumBinary += overallAqi(computeAllSubIndices(dataset[i], true, binaryMetrics));
        }
        binaryMetrics.elapsedNanos = System.nanoTime() - t1;

        System.out.println("\n--- Complexity Benchmark (" + readingsCount + " readings x " + POLLUTANTS.length + " pollutants) ---");
        System.out.printf("Linear Scan  : %.3f ms | Ops: %d | Time: O(m * k) | Checksum: %.1f%n",
                linearMetrics.elapsedNanos / 1e6, linearMetrics.operations, checksumLinear);
        System.out.printf("Binary Search: %.3f ms | Ops: %d | Time: O(m log k) | Checksum: %.1f%n",
                binaryMetrics.elapsedNanos / 1e6, binaryMetrics.operations, checksumBinary);
        System.out.println("Best/Avg/Worst note: Linear best is O(1) at index 0, worst is O(k) at end; Binary is O(log k) guaranteed.");
    }

    // =========================================================================
    // MODULE 2: Recursion, Memoization & Backtracking
    // =========================================================================

    static class ZoneEngine {
        private final Map<String, Double> memo = new HashMap<>();
        private int cacheHits = 0;
        private int computedNodes = 0;

        public void resetStats() {
            memo.clear();
            cacheHits = 0;
            computedNodes = 0;
        }

        // Recursive zone AQI aggregation with memoization -> O(N) time, O(N) space
        public double computeZoneAQI(ZoneNode zone) {
            if (memo.containsKey(zone.id)) {
                cacheHits++;
                return memo.get(zone.id);
            }
            if (zone.isLeaf()) {
                computedNodes++;
                double aqi = overallAqi(computeAllSubIndices(zone.reading.concentrations, true, null));
                memo.put(zone.id, aqi);
                return aqi;
            }
            double sum = 0.0;
            for (ZoneNode child : zone.children) {
                sum += computeZoneAQI(child);
            }
            double avg = zone.children.isEmpty() ? 0.0 : sum / zone.children.size();
            computedNodes++;
            memo.put(zone.id, avg);
            return avg;
        }

        public void printTreeReport(ZoneNode node, String indent) {
            Double val = memo.get(node.id);
            String aqiText = (val != null) ? String.format("%.1f (%s)", val, classifyAqi(val)) : "uncomputed";
            System.out.println(indent + "- " + node.name + " [" + node.id + "] -> AQI: " + aqiText);
            for (ZoneNode child : node.children) {
                printTreeReport(child, indent + "    ");
            }
        }

        public int getCacheHits() {
            return cacheHits;
        }

        public int getComputedNodes() {
            return computedNodes;
        }
    }

    // Backtracking over pollutant sub-indices (2^m subsets) to find highest combined subset average
    static class SubsetResult {
        double bestAvg = 0.0;
        List<String> bestCombo = new ArrayList<>();
    }

    public static void backtrackWorstSubset(double[] subIndices, int index, List<String> current, double currentSum, SubsetResult res) {
        if (!current.isEmpty()) {
            double avg = currentSum / current.size();
            if (avg > res.bestAvg) {
                res.bestAvg = avg;
                res.bestCombo = new ArrayList<>(current);
            }
        }
        if (index == subIndices.length) {
            return;
        }
        // Include current pollutant
        current.add(POLLUTANTS[index]);
        backtrackWorstSubset(subIndices, index + 1, current, currentSum + subIndices[index], res);
        current.remove(current.size() - 1);

        // Exclude current pollutant
        backtrackWorstSubset(subIndices, index + 1, current, currentSum, res);
    }

    // =========================================================================
    // Sample Data & Interactive Menu
    // =========================================================================

    private static ZoneNode buildSampleCityTree() {
        ZoneNode s1 = new ZoneNode("S-1.1", "North Gate Sensor",
                new StationReading("S-1.1", "10:00", new double[]{42.0, 65.0, 35.0, 22.0, 25.0, 48.0}));
        ZoneNode s2 = new ZoneNode("S-1.2", "Central Park Sensor",
                new StationReading("S-1.2", "10:00", new double[]{55.0, 80.0, 44.0, 28.0, 32.0, 52.0}));
        ZoneNode z1 = new ZoneNode("Z-1", "Zone 1 (North & Central)", null);
        z1.children.addAll(List.of(s1, s2));

        ZoneNode s3 = new ZoneNode("S-2.1", "Industrial Belt Sensor",
                new StationReading("S-2.1", "10:00", new double[]{135.0, 190.0, 88.0, 75.0, 82.0, 95.0}));
        ZoneNode s4 = new ZoneNode("S-2.2", "Highway Junction Sensor",
                new StationReading("S-2.2", "10:00", new double[]{98.0, 140.0, 72.0, 50.0, 68.0, 77.0}));
        ZoneNode z2 = new ZoneNode("Z-2", "Zone 2 (Industrial & Transit)", null);
        z2.children.addAll(List.of(s3, s4));

        ZoneNode city = new ZoneNode("CITY-01", "Metro City", null);
        city.children.addAll(List.of(z1, z2));
        return city;
    }

    private static void printSingleReadingReport(StationReading reading) {
        Metrics m = new Metrics();
        double[] subs = computeAllSubIndices(reading.concentrations, true, m);
        double aqi = overallAqi(subs);

        System.out.println("\n--- AQI Computation Result (" + reading.stationId + " @ " + reading.timestamp + ") ---");
        for (int i = 0; i < POLLUTANTS.length; i++) {
            System.out.printf("  %-6s : conc = %6.1f -> sub-index = %6.1f%n",
                    POLLUTANTS[i], reading.concentrations[i], subs[i]);
        }
        System.out.printf("Overall AQI: %.1f (%s) | Binary ops: %d%n", aqi, classifyAqi(aqi), m.operations);

        SubsetResult subsetRes = new SubsetResult();
        backtrackWorstSubset(subs, 0, new ArrayList<>(), 0.0, subsetRes);
        System.out.printf("Backtracking worst subset: %s (avg sub-index: %.1f)%n",
                subsetRes.bestCombo, subsetRes.bestAvg);
    }

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        ZoneNode cityRoot = buildSampleCityTree();
        ZoneEngine zoneEngine = new ZoneEngine();
        List<TrendEntry> trends = new ArrayList<>(List.of(
                new TrendEntry("08:00", "Z-1", 64.0),
                new TrendEntry("09:00", "Z-2", 148.0),
                new TrendEntry("10:00", "Z-1", 76.0),
                new TrendEntry("11:00", "Z-2", 215.0)
        ));

        while (true) {
            System.out.println("\n================ AirWatch: City AQI Monitor ================");
            System.out.println("1. Compute AQI for Custom Pollutant Readings");
            System.out.println("2. Run Complexity Benchmark (Linear vs. Binary Search)");
            System.out.println("3. Recursive Zone Aggregation (With Memoization)");
            System.out.println("4. View & Sort AQI Trend Report");
            System.out.println("5. Exit");
            System.out.print("Choose an option: ");

            if (!scanner.hasNextInt()) {
                break;
            }
            int choice = scanner.nextInt();

            switch (choice) {
                case 1 -> {
                    double[] conc = new double[POLLUTANTS.length];
                    for (int i = 0; i < POLLUTANTS.length; i++) {
                        System.out.print("Enter " + POLLUTANTS[i] + " concentration: ");
                        conc[i] = scanner.nextDouble();
                    }
                    StationReading custom = new StationReading("CUSTOM-1", "Now", conc);
                    printSingleReadingReport(custom);
                    double aqi = overallAqi(computeAllSubIndices(conc, true, null));
                    trends.add(new TrendEntry("Now", "CUSTOM-1", aqi));
                }
                case 2 -> {
                    System.out.print("Enter number of readings to benchmark (e.g., 50000): ");
                    int n = scanner.nextInt();
                    runComplexityBenchmark(Math.max(1, n));
                }
                case 3 -> {
                    zoneEngine.resetStats();
                    double cityAqi = zoneEngine.computeZoneAQI(cityRoot);
                    double cachedCityAqi = zoneEngine.computeZoneAQI(cityRoot); // second lookup hits cache
                    System.out.println("\n--- Recursive Zone Hierarchy & Memoization ---");
                    zoneEngine.printTreeReport(cityRoot, "");
                    System.out.printf("City AQI: %.1f (%s) | Re-query AQI: %.1f | Computed nodes: %d | Cache hits: %d%n",
                            cityAqi, classifyAqi(cityAqi), cachedCityAqi, zoneEngine.getComputedNodes(), zoneEngine.getCacheHits());
                }
                case 4 -> {
                    List<TrendEntry> sorted = new ArrayList<>(trends);
                    sorted.sort(Comparator.comparingDouble(t -> t.aqi));
                    System.out.println("\n--- Trend Report (Sorted Ascending by AQI) ---");
                    for (TrendEntry entry : sorted) {
                        System.out.printf("  %s | %-8s | AQI: %6.1f (%s)%n",
                                entry.timestamp, entry.zoneId, entry.aqi, classifyAqi(entry.aqi));
                    }
                }
                case 5 -> {
                    System.out.println("Exiting AirWatch.");
                    scanner.close();
                    return;
                }
                default -> System.out.println("Invalid option. Please choose 1-5.");
            }
        }
        scanner.close();
    }
}