package learn.testing.data;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import top.whgojp.modules.ticket.entity.Ticket;
import top.whgojp.modules.ticket.entity.TicketComment;
import top.whgojp.modules.ticket.mapper.TicketCommentMapper;
import top.whgojp.modules.ticket.mapper.TicketMapper;

@Component
public class TicketDatabaseHelper {
    @Autowired
    private TicketMapper ticketMapper;
    @Autowired
    private TicketCommentMapper ticketCommentMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

//    public Ticket getTicket(int ticketId){
//        return ticketMapper.selectById(ticketId);
//    }
    public Ticket getTicket(int id) {
        // 这里也可以用 queryForObject 映射到 Ticket 对象
        String sql = "SELECT * FROM ticket WHERE id = ?";
        return jdbcTemplate.queryForObject(sql, new BeanPropertyRowMapper<>(Ticket.class), id);
    }
    public void cleanUp(int ticketId){
        if(ticketId<=0) return;
        try{
            LambdaQueryWrapper<TicketComment> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(TicketComment::getTicketId,ticketId);
            ticketCommentMapper.delete(wrapper);
            ticketMapper.deleteById(ticketId);
            System.out.println("🧹 数据清理成功，工单 ID: " + ticketId);
        }catch (Exception e){
            System.err.println("⚠️ 数据清理失败，遗留工单 ID: " + ticketId);
            e.printStackTrace();
            throw new RuntimeException("测试数据清理失败，工单 ID: " + ticketId, e);
        }
    }

    public void cleanUpHistoricalRubbish() {
        try {
            // 1. 先清理关联的评论（防止外键约束报错）
            String deleteCommentsSql = "DELETE c FROM ticket_comment c " +
                    "JOIN ticket t ON c.ticket_id = t.id " +
                    "WHERE t.title LIKE 'API-test-%' AND t.create_time < NOW() - INTERVAL 1 DAY";

            // 2. 清理工单
            String deleteTicketsSql = "DELETE FROM ticket WHERE title LIKE 'API-test-%' AND create_time < NOW() - INTERVAL 1 DAY";

            int deletedComments = jdbcTemplate.update(deleteCommentsSql);
            int deletedTickets = jdbcTemplate.update(deleteTicketsSql);

            if (deletedTickets > 0) {
                System.out.println("🧹 历史垃圾清理完毕：删除了 " + deletedTickets + " 条工单，"
                        + deletedComments + " 条评论。");
            }
        } catch (Exception e) {
            System.err.println("⚠️ 历史垃圾清理失败：" + e.getMessage());
            // 前置清理失败通常不阻断主测试，打印日志即可
        }
    }

}
