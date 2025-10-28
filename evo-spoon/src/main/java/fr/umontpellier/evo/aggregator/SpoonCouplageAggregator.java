package fr.umontpellier.evo.aggregator;

import fr.umontpellier.evo.SourceAggregator;
import fr.umontpellier.evo.SpoonSourceAggregator;
import lombok.Data;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.declaration.CtClass;
import spoon.reflect.declaration.CtMethod;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public class SpoonCouplageAggregator extends SpoonSourceAggregator<SpoonCouplageAggregator.Result> {

    private final Result result = new Result();

    @Override
    public <T> void visitCtMethod(CtMethod<T> m) {
        var parent = ((CtClass<?>) m.getParent()).getSimpleName();
        if (m.getBody() == null) {
            super.visitCtMethod(m);
            return;
        }
        for (var statement: m.getBody().getStatements()) {
            if (statement instanceof CtInvocation<?>) {
                try {
                    var invocation = (CtInvocation<?>) statement;
                    if (invocation.getTarget() == null) continue;
                    var targetType = invocation.getTarget().getType();
                    if (targetType == null) continue;
                    var targetName = targetType.getSimpleName();
                    // ignore internal calls
                    if (parent.equals(targetName)) continue;
                    // ignore java.* library calls when fully qualified available
                    var fqName = targetType.getQualifiedName();
                    if (fqName != null && fqName.startsWith("java.")) continue;

                    var couple = Set.of(parent, targetName);
                    result.couplages.put(couple, result.couplages.getOrDefault(couple, 0) + 1);
                } catch (Exception e) {
                    // be robust: ignore problematic invocations
                }
            }
        }
        super.visitCtMethod(m);
    }

    @Override
    public SpoonCouplageAggregator.Result result() {
        return result;
    }

    /**
     * Returns a normalized coupling map where weights are in [0,1].
     * Normalization is done by dividing by the total number of inter-class calls.
     */
    public Map<Set<String>, Double> normalizedCoupling() {
        var total = result.couplages.values().stream().mapToInt(i -> i).sum();
        if (total == 0) return Map.of();
        return result.couplages.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        e -> e.getValue() / (double) total
                ));
    }

    public void exportCouplingToCSV(Map<Set<String>, Double> coupling, String filePath) throws IOException {
        Path p = Paths.get(filePath);
        Files.createDirectories(p.getParent());
        try (BufferedWriter w = Files.newBufferedWriter(p)) {
            w.write("classA,classB,weight\n");
            for (var entry : coupling.entrySet()) {
                var it = entry.getKey().iterator();
                String a = it.next();
                String b = it.next();
                w.write(String.format("%s,%s,%.6f\n", a, b, entry.getValue()));
            }
        }
    }

    public void exportCouplingToDot(Map<Set<String>, Double> coupling, String filePath) throws IOException {
        Path p = Paths.get(filePath);
        Files.createDirectories(p.getParent());
        try (BufferedWriter w = Files.newBufferedWriter(p)) {
            w.write("graph coupling {\n");
            w.write("  overlap=false;\n");
            w.write("  splines=true;\n");
            for (var entry : coupling.entrySet()) {
                var it = entry.getKey().iterator();
                String a = it.next();
                String b = it.next();
                double weight = entry.getValue();
                double pen = 1 + 8 * weight; // penwidth scaled
                String label = String.format("%.4f", weight);
                w.write(String.format("  \"%s\" -- \"%s\" [label=\"%s\", penwidth=%.2f];\n", a, b, label, pen));
            }
            w.write("}\n");
        }
    }

    @Data
    public static class Result implements SourceAggregator.Result {
        private final Map<Set<String>, Integer> couplages = new HashMap<>();
    }

}