package com.example.seckill.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OrderMapper {
    @Insert("INSERT INTO seckill_order (user_id, goods_id) VALUES (#{userId}, #{goodsId})")
    int insert(@Param("userId") String userId, @Param("goodsId") long goodsId);

    @Select("SELECT COUNT(*) FROM seckill_order")
    long count();

    @Delete("DELETE FROM seckill_order")
    int clear();
}
