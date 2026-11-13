package com.duotodo.mapper.typehandler;

import com.duotodo.entity.GoalStatus;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * {@link GoalStatus} ↔ TINYINT 的映射。
 *
 * @see RelationStatusTypeHandler
 */
public class GoalStatusTypeHandler extends BaseTypeHandler<GoalStatus> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, GoalStatus parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setInt(i, parameter.getCode());
    }

    @Override
    public GoalStatus getNullableResult(ResultSet rs, String columnName) throws SQLException {
        int code = rs.getInt(columnName);
        return rs.wasNull() ? null : GoalStatus.of(code);
    }

    @Override
    public GoalStatus getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        int code = rs.getInt(columnIndex);
        return rs.wasNull() ? null : GoalStatus.of(code);
    }

    @Override
    public GoalStatus getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        int code = cs.getInt(columnIndex);
        return cs.wasNull() ? null : GoalStatus.of(code);
    }
}
