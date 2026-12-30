<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { actions, kindLabels, write, yuan, type Action, type Aftercare, type Kind, type Order, type Review } from '@/api/mall'

const emit = defineEmits<{changed:[]}>()
const visible = ref(false)
const busy = ref(false)
const action = ref<Action>('SHIP')
const row = ref<Order|Review|Aftercare>()
const detail = ref({carrier:'',trackingNo:'',memo:'',refundRef:''})
const kind = ref<Kind>('REFUND')
const amount = ref(0)
const isShipment = computed(()=>action.value==='SHIP'||action.value==='REPLACE')
const memoLabel = computed(()=>({
  OPEN:'售后原因',REJECT:'驳回原因',RECEIVE:'验收说明',DECLINE:'驳回原因',REPLY:'商家回复',
  SHIP:'发货备注',REPLACE:'补发备注',REFUND:'退款说明',APPROVE:'审核意见',PASS:'审核意见'
})[action.value])
const required = computed(()=>['OPEN','REJECT','RECEIVE','DECLINE','REPLY'].includes(action.value))
function open(next:Action,record:Order|Review|Aftercare) {
  action.value=next
  row.value=record
  detail.value={carrier:'',trackingNo:'',memo:'',refundRef:''}
  kind.value='REFUND'
  amount.value='paid' in record ? record.paid??0 : 0
  visible.value=true
}
async function submit() {
  if (busy.value||!row.value) return
  const {memo,carrier,trackingNo,refundRef}=detail.value
  if (isShipment.value&&(!carrier||!trackingNo)) return ElMessage.warning('请填写承运商和运单号')
  if (required.value&&!memo) return ElMessage.warning(`请填写${memoLabel.value}`)
  if (action.value==='REFUND'&&!refundRef) return ElMessage.warning('请填写退款凭证号')
  if (action.value==='OPEN' && kind.value!=='EXCHANGE' && !(amount.value>0)) return ElMessage.warning('请核对退款金额')
  busy.value=true
  const id=row.value.id
  try {
    switch(action.value) {
      case 'OPEN':
        await write(`admin/orders/${id}/returns`,{kind:kind.value,amount:amount.value,reason:memo})
        break
      case 'SHIP':
        await write(`admin/orders/${id}/ship`,detail.value)
        break
      case 'REPLY':
        await write(`admin/reviews/${id}/reply`,{content:memo})
        break
      case 'PASS':
      case 'DECLINE':
        await write(`product-review/${id}/audit`,null,'put',{status:action.value==='PASS'?1:2,auditRemark:memo})
        break
      default:
        await write(`admin/returns/${id}/${action.value}`,detail.value)
    }
    ElMessage.success(`${actions[action.value]}成功`)
    visible.value=false
    emit('changed')
  } catch { /* The error is shown by the shared request handler. */ }
  finally { busy.value=false }
}
defineExpose({open})
</script>
<template>
  <el-dialog v-model="visible" :title="actions[action]" width="min(490px,95vw)" :close-on-click-modal="false"
    :close-on-press-escape="!busy" :show-close="!busy" destroy-on-close>
    <div v-if="row" class="context">
      <b>{{ row.productName }} <template v-if="'quantity' in row"> × {{ row.quantity }}</template></b>
      <div>{{ row.orderNo }}</div>
      <p v-if="'content' in row">{{ row.content }}</p>
      <p v-if="'reason' in row">{{ kindLabels[row.kind] }} · {{ row.reason }}
        <template v-if="row.kind!=='EXCHANGE'"> · {{ yuan(row.amount) }}</template>
      </p>
    </div>
    <el-form label-position="top" @submit.prevent="submit">
      <template v-if="action==='OPEN' && row && 'paid' in row">
        <el-form-item label="售后类型">
          <el-radio-group v-model="kind">
            <el-radio-button v-for="(label,key) in kindLabels" :key="key" :value="key"
              :disabled="row.status===1 && key!=='REFUND'">{{ label }}</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="kind!=='EXCHANGE'" :label="`退款金额 · 实付 ${yuan(row.paid)}`" required>
          <el-input-number v-model="amount" :min="0.01" :max="row.paid??0" :precision="2" :disabled="row.status===1"/>
        </el-form-item>
        <p class="muted">{{ row.status===1?'未发货仅支持全额退款，登记后释放商城预占。':'每单处理一次售后。退换货按整单验收入库，仅退款不回补库存。' }}</p>
      </template>
      <template v-if="isShipment">
        <el-form-item label="承运商" required><el-input v-model.trim="detail.carrier" placeholder="填写承运商" maxlength="64"/></el-form-item>
        <el-form-item label="运单号" required><el-input v-model.trim="detail.trackingNo" placeholder="填写运单号" maxlength="100"/></el-form-item>
      </template>
      <template v-if="action==='REFUND'">
        <p>请在完成线下退款后登记，此操作不会发起支付。</p>
        <el-form-item label="退款凭证号" required><el-input v-model.trim="detail.refundRef" placeholder="填写退款凭证号" maxlength="100"/></el-form-item>
      </template>
      <p v-if="action==='RECEIVE'">确认退件已验收，可重新入库。提交后将增加对应商城 SKU 的库存。</p>
      <p v-if="action==='REPLACE'">确认补发原规格与原数量，提交后将扣减商城库存。</p>
      <el-form-item :label="memoLabel" :required="required">
        <el-input v-model.trim="detail.memo" type="textarea" :rows="3" :maxlength="action==='REPLY'?2000:500"
          show-word-limit :placeholder="`填写${memoLabel}`"/>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="busy" @click="visible=false">取消</el-button>
      <el-button :loading="busy" type="primary" @click="submit">确认{{ actions[action] }}</el-button>
    </template>
  </el-dialog>
</template>
<style scoped>
.context { border-left:3px solid #2f50cf;padding:5px 12px;overflow-wrap:anywhere;margin:0 0 20px;line-height:1.65 }
.context p { margin:6px 0 0 }
.context div { font-size:13px;color:#607087 }
</style>
