package ai.docling.client.tester.parity.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

// A recursive merge is provisional until every ancestor it depends on has passed.
// When cycles overlap, carry all dependent pairs up together, even if the outer dependency was discovered last.
final class MergeTracker {
  private final LinkedHashMap<Pair, Pending> active = new LinkedHashMap<>();
  private final Map<Class<?>, Set<String>> absorbed = new HashMap<>();

  record Pair(
      String schemaName,
      Class<?> javaType) {
  }

  private static final class Pending {
    private final Set<Pair> ancestors = new HashSet<>();
    private final Set<Pair> members = new HashSet<>();
  }

  boolean beginMerge(Pair pair) {
    if (this.active.containsKey(pair)) {
      currentMerge().ancestors.add(pair);
      return false;
    }
    else {
      this.active.put(pair, new Pending());
      return true;
    }
  }

  void finishMerge(Pair pair, boolean compatible) {
    var pending = this.active.remove(pair);

    if (!compatible) {
      return;
    }

    pending.members.add(pair);
    pending.ancestors.remove(pair);

    if (pending.ancestors.isEmpty()) {
      for (var member : pending.members) {
        this.absorbed.computeIfAbsent(member.javaType(), type -> new HashSet<>())
            .add(member.schemaName());
      }
    }
    else {
      var parent = currentMerge();
      parent.ancestors.addAll(pending.ancestors);
      parent.members.addAll(pending.members);
    }
  }

  private Pending currentMerge() {
    return this.active.lastEntry()
        .getValue();
  }

  Set<String> absorbedBy(Class<?> javaType) {
    return this.absorbed.getOrDefault(javaType, Set.of());
  }
}
