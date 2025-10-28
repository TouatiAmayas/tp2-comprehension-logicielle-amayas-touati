package fr.umontpellier.evo;

import fr.umontpellier.evo.aggregator.SpoonCouplageAggregator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;

public class MainTP2 {

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.err.println("Usage: MainTP2 <source-root>");
            System.exit(1);
        }
        Path root = Paths.get(args[0]);

        // Extract couplings using SpoonCouplageAggregator
        var sources = SpoonSourceLoader.INSTANCE.load(root);
        var couplages = sources.stream()
                .map(p -> p.accept(new SpoonCouplageAggregator()).couplages())
                .map(Map::entrySet)
                .flatMap(Set::stream)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, Integer::sum));

        int total = couplages.values().stream().mapToInt(i -> i).sum();
        var classes = couplages.keySet().stream().flatMap(Set::stream).distinct().collect(Collectors.toSet());
        int classCount = classes.size();

        // Normalize coupling
        Map<Set<String>, Double> normalized = new HashMap<>();
        if (total > 0) {
            for (var e : couplages.entrySet()) normalized.put(e.getKey(), e.getValue() / (double) total);
        }

        // Ensure out directory
        Path out = Paths.get("out");
        if (Files.notExists(out)) Files.createDirectories(out);

        // Export coupling
        var exporter = new SpoonCouplageAggregator();
        try {
            exporter.exportCouplingToCSV(normalized, out.resolve("coupling.csv").toString());
            exporter.exportCouplingToDot(normalized, out.resolve("coupling.dot").toString());
        } catch (IOException e) {
            System.err.println("Failed to export coupling files: " + e.getMessage());
        }

        // Clustering
        var dendro = ClassClusterizer.clusterize(couplages, total);

        double cp = 0.05;
        int maxModules = Math.max(1, (int) Math.ceil(classCount / 2.0));

        var modules = dendro.extractModules(normalized, cp, maxModules);

        try {
            ClassClusterizer.exportModulesToTxt(modules, out.resolve("modules.txt").toString());
            ClassClusterizer.exportDendrogramToDot(dendro, out.resolve("dendrogram.dot").toString());
        } catch (IOException e) {
            System.err.println("Failed to export modules/dendrogram: " + e.getMessage());
        }

        // Summary
        System.out.println("Classes analysées : " + classCount);
        System.out.println("Appels inter-classes : " + total);
        System.out.println("Modules trouvés : " + modules.size());
        System.out.println("Seuil CP : " + cp);
    }
}