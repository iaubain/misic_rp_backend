package rw.misic.parkingmanager.utilities.query;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
public class FilterRequest {

    private List<FilterCriterion> filters = new ArrayList<>();
    private List<SortCriterion> sort = new ArrayList<>();
    private int page = 0;
    private int size = 20;

    /**
     * When true, top-level criteria are OR-ed; default false (AND). Nested OR groups aren't supported here —
     * if you need them, build a Specification manually.
     */
    private boolean orMode = false;
}
