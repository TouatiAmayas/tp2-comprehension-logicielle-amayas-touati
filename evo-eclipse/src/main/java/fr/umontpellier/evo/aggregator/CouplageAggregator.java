package fr.umontpellier.evo.aggregator;

import fr.umontpellier.evo.EclipseSourceParser;
import fr.umontpellier.evo.EclipseSourceAggregator;
import fr.umontpellier.evo.SourceParser;
import lombok.Data;
import lombok.Getter;
import org.eclipse.jdt.core.dom.*;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;

public class CouplageAggregator extends EclipseSourceAggregator<CouplageAggregator.Result> {

    @Getter
    private final Result result = new Result();
    private final Stack<Map<String, String>> variableTypes = new Stack<>();
    private final Stack<String> currentClass = new Stack<>();

    public CouplageAggregator(SourceParser caller) {
        super(caller);
    }

    private static String removeGenerics(String typeWithGenerics) {
        // Use a more advanced regex to handle nested generics
        while (typeWithGenerics.contains("<")) {
            typeWithGenerics = typeWithGenerics.replaceAll("<[^<>]*>", "");
        }
        return typeWithGenerics;
    }

    @Override
    public boolean visit(TypeDeclaration node) {
        currentClass.push(node.getName().getFullyQualifiedName());
        variableTypes.push(new HashMap<>());
        return super.visit(node);
    }

    @Override
    public void endVisit(TypeDeclaration node) {
        if (!currentClass.isEmpty()) currentClass.pop();
        if (!variableTypes.isEmpty()) variableTypes.pop();
        super.endVisit(node);
    }

    @Override
    public boolean visit(MethodDeclaration node) {
        variableTypes.push(new HashMap<>());
        return super.visit(node);
    }

    @Override
    public void endVisit(MethodDeclaration node) {
        if (!variableTypes.isEmpty()) variableTypes.pop();
        super.endVisit(node);
    }

    @Override
    public boolean visit(FieldDeclaration node) {
        String type = removeGenerics(node.getType().toString());
        for (var fragment: node.fragments()) {
            if (fragment instanceof VariableDeclaration) {
                String name = ((VariableDeclaration) fragment).getName().getFullyQualifiedName();
                variableTypes.peek().put(name, type);
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(VariableDeclarationStatement node) {
        String type = removeGenerics(node.getType().toString());
        for (var fragment: node.fragments()) {
            if (fragment instanceof VariableDeclaration) {
                String name = ((VariableDeclaration) fragment).getName().getFullyQualifiedName();
                variableTypes.peek().put(name, type);
            }
        }
        return super.visit(node);
    }

    @Override
    public boolean visit(MethodInvocation node) {
        // if no expression, likely a call to this or static; ignore for inter-class coupling
        if (node.getExpression() == null) return super.visit(node);

        String expr = node.getExpression().toString();
        var type = "Unknown";
        // search variable types from innermost to outer
        ListIterator<Map<String, String>> it = variableTypes.listIterator(variableTypes.size());
        while (it.hasPrevious()) {
            Map<String, String> map = it.previous();
            if (map.containsKey(expr)) {
                type = map.get(expr);
                break;
            }
        }
        // if not found, use the raw expression as a fallback (could be ClassName)
        if ("Unknown".equals(type)) type = expr;

        var source = currentClass.isEmpty() ? "Unknown" : currentClass.peek();
        // ignore internal calls
        if (source.equals(type)) return super.visit(node);
        // ignore java.* calls
        if (type != null && type.startsWith("java.")) return super.visit(node);
        if (type == null || "Unknown".equals(type)) return super.visit(node);

        var couple = Set.of(removeGenerics(type), source);
        result.couplages.put(couple, result.couplages.getOrDefault(couple, 0) + 1);

        return super.visit(node);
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
        if (p.getParent() != null) Files.createDirectories(p.getParent());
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
        if (p.getParent() != null) Files.createDirectories(p.getParent());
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
    public static class Result implements EclipseSourceAggregator.Result {
        private final Map<Set<String>, Integer> couplages = new HashMap<>();
    }

}