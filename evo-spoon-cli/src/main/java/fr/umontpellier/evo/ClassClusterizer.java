package fr.umontpellier.evo;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;

public class ClassClusterizer {

    /**
     * Clusterize using a coupling map with integer weights and a total for normalization.
     */
    public static Dendrogram clusterize(Map<Set<String>, Integer> couplings, int total) {
        Map<Set<String>, Double> normalized = new HashMap<>();
        if (total > 0) {
            for (var e : couplings.entrySet()) {
                normalized.put(e.getKey(), e.getValue() / (double) total);
            }
        }
        return clusterize(normalized);
    }

    /**
     * Clusterize using a normalized coupling map (weights in [0,1]).
     */
    public static Dendrogram clusterize(Map<Set<String>, Double> coupling) {
        // collect all class names
        Set<String> classes = coupling.keySet().stream().flatMap(Set::stream).collect(Collectors.toSet());
        // create initial singleton clusters
        Map<String, Cluster> singletons = new HashMap<>();
        for (String c : classes) {
            // use the full constructor for leaf clusters
            singletons.put(c, new Cluster(Set.of(c), null, null, 0.0));
        }

        List<Cluster> clusters = new ArrayList<>(singletons.values());
        Dendrogram dendro = new Dendrogram();

        // If there are zero or one class, nothing to merge
        if (clusters.size() <= 1) return dendro;

        // Agglomerative clustering (average-link)
        while (clusters.size() > 1) {
            double bestScore = Double.NEGATIVE_INFINITY;
            int bi = -1, bj = -1;
            for (int i = 0; i < clusters.size(); i++) {
                for (int j = i + 1; j < clusters.size(); j++) {
                    double score = averageLinkScore(clusters.get(i), clusters.get(j), coupling);
                    if (score > bestScore) {
                        bestScore = score;
                        bi = i;
                        bj = j;
                    }
                }
            }
            if (bi < 0 || bj < 0) break;
            Cluster a = clusters.get(bi);
            Cluster b = clusters.get(bj);
            Cluster merged = Cluster.merge(a, b, bestScore);
            dendro.addStep(a, b, merged, bestScore);
            // replace a and b by merged
            if (bi > bj) { int tmp = bi; bi = bj; bj = tmp; }
            clusters.remove(bj);
            clusters.remove(bi);
            clusters.add(merged);
        }

        return dendro;
    }

    private static double averageLinkScore(Cluster a, Cluster b, Map<Set<String>, Double> coupling) {
        double sum = 0.0;
        int count = 0;
        for (String x : a.classNames) {
            for (String y : b.classNames) {
                if (x.equals(y)) continue;
                Set<String> pair = Set.of(x, y);
                sum += coupling.getOrDefault(pair, 0.0);
                count++;
            }
        }
        return count > 0 ? sum / count : 0.0;
    }

    public static void exportModulesToTxt(List<Cluster> modules, String filePath) throws IOException {
        Path p = Paths.get(filePath);
        if (p.getParent() != null) Files.createDirectories(p.getParent());
        try (BufferedWriter w = Files.newBufferedWriter(p)) {
            int id = 1;
            for (Cluster m : modules) {
                w.write(String.format("Module %d (%d classes):\n", id++, m.classNames.size()));
                for (String c : new TreeSet<>(m.classNames)) {
                    w.write("  " + c + "\n");
                }
                w.write("\n");
            }
        }
    }

    public static void exportDendrogramToDot(Dendrogram dendro, String filePath) throws IOException {
        Path p = Paths.get(filePath);
        if (p.getParent() != null) Files.createDirectories(p.getParent());
        try (BufferedWriter w = Files.newBufferedWriter(p)) {
            w.write("digraph dendrogram {\n");
            w.write("  node [shape=box];\n");
            int id = 0;
            Map<Cluster, String> ids = new IdentityHashMap<>();
            for (Dendrogram.Step s : dendro.getSteps()) {
                if (!ids.containsKey(s.cluster1)) ids.put(s.cluster1, "n" + (id++));
                if (!ids.containsKey(s.cluster2)) ids.put(s.cluster2, "n" + (id++));
                if (!ids.containsKey(s.mergedCluster)) ids.put(s.mergedCluster, "n" + (id++));
                String id1 = ids.get(s.cluster1);
                String id2 = ids.get(s.cluster2);
                String mid = ids.get(s.mergedCluster);
                w.write(String.format("  %s [label=\"%s\"];\n", id1, labelPreview(s.cluster1)));
                w.write(String.format("  %s [label=\"%s\"];\n", id2, labelPreview(s.cluster2)));
                w.write(String.format("  %s [label=\"%s\"];\n", mid, labelPreview(s.mergedCluster)));
                w.write(String.format("  %s -> %s [label=\"%.4f\"];\n", mid, id1, s.weight));
                w.write(String.format("  %s -> %s [label=\"%.4f\"];\n", mid, id2, s.weight));
            }
            w.write("}\n");
        }
    }

    private static String labelPreview(Cluster c) {
        String preview = c.classNames.stream().limit(4).collect(Collectors.joining(", "));
        if (c.classNames.size() > 4) preview += ", ...";
        return preview + " (" + c.classNames.size() + ")";
    }

    // Cluster and Dendrogram classes
    public static class Cluster {
        final Set<String> classNames;
        final Cluster left;
        final Cluster right;
        final double weight; // link weight at which it was created

        private Cluster(Set<String> classNames, Cluster left, Cluster right, double weight) {
            this.classNames = new HashSet<>(classNames);
            this.left = left;
            this.right = right;
            this.weight = weight;
        }

        public static Cluster merge(Cluster a, Cluster b, double weight) {
            Set<String> merged = new HashSet<>(a.classNames);
            merged.addAll(b.classNames);
            return new Cluster(merged, a, b, weight);
        }

        public Set<String> getClassNames() { return Collections.unmodifiableSet(classNames); }

        public boolean isLeaf() { return left == null && right == null; }

        public double internalAverage(Map<Set<String>, Double> coupling) {
            List<String> list = new ArrayList<>(classNames);
            double sum = 0.0;
            int count = 0;
            for (int i = 0; i < list.size(); i++) {
                for (int j = i + 1; j < list.size(); j++) {
                    sum += coupling.getOrDefault(Set.of(list.get(i), list.get(j)), 0.0);
                    count++;
                }
            }
            return count > 0 ? sum / count : 0.0;
        }
    }

    public static class Dendrogram {
        private final List<Step> steps = new ArrayList<>();

        public void addStep(Cluster c1, Cluster c2, Cluster merged, double weight) {
            steps.add(new Step(c1, c2, merged, weight));
        }

        public List<Step> getSteps() { return Collections.unmodifiableList(steps); }

        public Cluster getRoot() {
            if (steps.isEmpty()) return null;
            return steps.get(steps.size() - 1).mergedCluster;
        }

        /**
         * Backwards-compatible helper used by existing CLI: return top N clusters (largest first)
         */
        public Set<Cluster> getTopModules(int maxModules) {
            // collect all merged clusters
            Set<Cluster> current = new HashSet<>();
            for (Step s : steps) current.add(s.mergedCluster);
            List<Cluster> list = new ArrayList<>(current);
            list.sort(Comparator.comparingInt(c -> -c.classNames.size()));
            return new HashSet<>(list.stream().limit(maxModules).collect(Collectors.toSet()));
        }

        public List<Cluster> extractModules(Map<Set<String>, Double> coupling, double cp, int maxModules) {
            Cluster root = getRoot();
            if (root == null) {
                // build from singletons if no steps
                Set<String> classes = coupling.keySet().stream().flatMap(Set::stream).collect(Collectors.toSet());
                List<Cluster> res = new ArrayList<>();
                for (String c : classes) res.add(new Cluster(Set.of(c), null, null, 0.0));
                return res;
            }
            List<Cluster> modules = new ArrayList<>();
            modules.add(root);
            while (modules.size() < maxModules) {
                // find module to split: the one with lowest internal average coupling and that is splittable
                double minAvg = Double.POSITIVE_INFINITY;
                int indexToSplit = -1;
                for (int i = 0; i < modules.size(); i++) {
                    Cluster m = modules.get(i);
                    if (m.isLeaf()) continue;
                    double avg = m.internalAverage(coupling);
                    if (avg < minAvg) {
                        minAvg = avg;
                        indexToSplit = i;
                    }
                }
                if (indexToSplit == -1) break; // no splittable module
                if (minAvg >= cp) break; // stopping criterion
                Cluster toSplit = modules.remove(indexToSplit);
                modules.add(toSplit.left);
                modules.add(toSplit.right);
            }
            return modules;
        }

        static class Step {
            final Cluster cluster1;
            final Cluster cluster2;
            final Cluster mergedCluster;
            final double weight;

            Step(Cluster cluster1, Cluster cluster2, Cluster mergedCluster, double weight) {
                this.cluster1 = cluster1;
                this.cluster2 = cluster2;
                this.mergedCluster = mergedCluster;
                this.weight = weight;
            }
        }
    }
}