package com.example.seckill.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface GoodsMapper {
    @Select("SELECT stock FROM goods WHERE id = #{id}")
    Integer findStock(@Param("id") long id);

    @Update("UPDATE goods SET stock = #{stock} WHERE id = #{id}")
    int updateStock(@Param("id") long id, @Param("stock") int stock);
}
