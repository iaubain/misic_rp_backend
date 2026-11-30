package rw.misic.parkingmanager.utilities.query;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SortCriterion {

    public enum Direction {
        ASC, DESC
    }

    private String field;
    private Direction direction = Direction.ASC;
}
