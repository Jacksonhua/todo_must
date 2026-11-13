package com.duotodo.mapper.typehandler;

import com.duotodo.entity.RelationStatus;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

/**
 * {@link RelationStatus} ↔ TINYINT 的映射。
 *
 * <p>显式写出来，而不是依赖框架的隐式枚举约定 —— 这样读代码就能确认映射关系。
 */
public class RelationStatusTypeHandler extends BaseTypeHandler<RelationStatus> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, RelationStatus parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setInt(i, parameter.getCode());
    }

    @Override
    public RelationStatus getNullableResult(ResultSet rs, String columnName) throws SQLException {
        int code = rs.getInt(columnName);
        return rs.wasNull() ? null : RelationStatus.of(code);
    }

    @Override
    public RelationStatus getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        int code = rs.getInt(columnIndex);
        return rs.wasNull() ? null : RelationStatus.of(code);
    }

    @Override
    public RelationStatus getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        int code = cs.getInt(columnIndex);
        return cs.wasNull() ? null : RelationStatus.of(code);
    }
}
